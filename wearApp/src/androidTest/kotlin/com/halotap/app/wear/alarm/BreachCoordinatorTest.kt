package com.halotap.app.wear.alarm

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.Configuration
import androidx.work.CoroutineWorker
import androidx.work.ListenableWorker
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkQuery
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import androidx.work.workDataOf
import com.halotap.app.BreachReason
import com.halotap.app.PowerLoss
import com.halotap.app.escalation.RelayedBreach
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The alarm side is not asserted on: `AlarmManager` has no readable schedule. */
class BreachCoordinatorTest {

    private val context: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    private fun tokens() = BreachTokens(context)

    @BeforeTest
    @AfterTest
    fun clearTokens() {
        listOf(BreachTokens.PREFERENCES, PhoneHandoffs.PREFERENCES).forEach {
            context.getSharedPreferences(it, Context.MODE_PRIVATE).edit().clear().commit()
        }
    }

    /** Stands in for a send still waiting on the radio: its work never finishes on its own. */
    private val stillSending = workers { appContext, parameters ->
        object : CoroutineWorker(appContext, parameters) {
            override suspend fun doWork(): Result = awaitCancellation()
        }
    }

    /** Finishes at once and reports which breach it sent, as the real worker does. */
    private val sendsAtOnce = workers { appContext, parameters ->
        object : CoroutineWorker(appContext, parameters) {
            override suspend fun doWork(): Result {
                val token = inputData.getLong(EscalationWorker.KEY_TOKEN, 0L)
                return Result.success(
                    workDataOf(
                        EscalationWorker.KEY_TOKEN to token,
                        EscalationWorker.KEY_SUMMARY to "sent $token",
                    ),
                )
            }
        }
    }

    private fun workers(create: (Context, WorkerParameters) -> ListenableWorker) =
        object : WorkerFactory() {
            override fun createWorker(
                appContext: Context,
                workerClassName: String,
                workerParameters: WorkerParameters,
            ): ListenableWorker = create(appContext, workerParameters)
        }

    @BeforeTest
    fun useTestWorkManager() = useWorkers(stillSending)

    private fun useWorkers(factory: WorkerFactory) {
        WorkManagerTestInitHelper.initializeTestWorkManager(
            context,
            Configuration.Builder()
                .setExecutor(SynchronousExecutor())
                .setWorkerFactory(factory)
                .build(),
        )
    }

    private fun escalations(): List<WorkInfo> =
        WorkManager.getInstance(context)
            .getWorkInfos(WorkQuery.fromStates(WorkInfo.State.values().toList()))
            .get()

    private fun coordinator() = BreachCoordinator(context)

    private fun interruptedSessionFound(armedSinceMillis: Long?, nowMillis: Long = 60_000) =
        PowerLoss.interruptedSessionFound(
            armedSinceMillis = armedSinceMillis,
            nowMillis = nowMillis,
            openBreachToken = tokens().openToken(),
            handledBreachToken = tokens().handledToken(),
        )

    @Test
    fun openingAChallengeRecordsItsDeadlineAsTheBreachIdentity() {
        coordinator().challengeOpened(deadlineElapsedRealtime = 40_000)

        assertEquals(40_000L, tokens().openToken())
        assertEquals(0L, tokens().handledToken())
    }

    @Test
    fun anOpenChallengeThatLostPowerIsReportedAsInterrupted() {
        coordinator().challengeOpened(deadlineElapsedRealtime = 40_000)

        assertTrue(
            interruptedSessionFound(armedSinceMillis = 30_000),
            "a watch that died mid-challenge has to admit it stopped watching",
        )
    }

    @Test
    fun anOrdinaryDisarmLeavesNothingToAnnounceOnTheNextBoot() {
        coordinator().challengeOpened(deadlineElapsedRealtime = 40_000)
        coordinator().standDown()

        assertEquals(0L, tokens().openToken())
        assertFalse(interruptedSessionFound(armedSinceMillis = null))
    }

    @Test
    fun clearingASentAlertAlsoStopsTheNextBootCryingPowerLoss() {
        coordinator().challengeOpened(deadlineElapsedRealtime = 40_000)
        tokens().markHandled(token = 40_000)

        coordinator().alertCleared()

        assertEquals(0L, tokens().openToken())
        assertFalse(interruptedSessionFound(armedSinceMillis = null))
    }

    @Test
    fun anAlertAlreadyHandledIsNotRereportedAsAPowerLoss() {
        coordinator().challengeOpened(deadlineElapsedRealtime = 40_000)
        tokens().markHandled(token = 40_000)

        assertFalse(interruptedSessionFound(armedSinceMillis = 30_000))
    }

    @Test
    fun armingAgainReplacesTheOpenTokenAndKeepsTheHandledOne() {
        coordinator().challengeOpened(deadlineElapsedRealtime = 40_000)
        tokens().markHandled(token = 40_000)

        coordinator().challengeOpened(deadlineElapsedRealtime = 90_000)

        assertEquals(90_000L, tokens().openToken())
        assertEquals(40_000L, tokens().handledToken())
    }

    @Test
    fun disarmingALaterChallengeLeavesAnEarlierBreachStillSending() {
        coordinator().challengeOpened(deadlineElapsedRealtime = 40_000)
        coordinator().breachNow(BreachReason.DURESS)
        val duress = escalations().single()

        coordinator().challengeOpened(deadlineElapsedRealtime = 90_000)
        coordinator().standDown()

        val state = WorkManager.getInstance(context).getWorkInfoById(duress.id).get()?.state
        assertFalse(
            state == null || state.isFinished,
            "a later disarm must not recall a duress alert still being sent, but it was $state",
        )
    }

    @Test
    fun aNewBreachIsSentWhileAnEarlierOneIsStillSending() {
        coordinator().challengeOpened(deadlineElapsedRealtime = 40_000)
        coordinator().breachNow(BreachReason.WRONG_SECRET)
        coordinator().alertCleared()

        coordinator().challengeOpened(deadlineElapsedRealtime = 90_000)
        coordinator().breachNow(BreachReason.DURESS)

        assertEquals(2, escalations().count { !it.state.isFinished }, "the second breach was dropped")
    }

    @Test
    fun theAlarmAndTheRunningAppStillSendOneBreachOnlyOnce() {
        coordinator().challengeOpened(deadlineElapsedRealtime = 40_000)
        EscalationWorker.enqueue(context, BreachReason.DEADLINE_PASSED, token = 40_000)
        coordinator().breachNow(BreachReason.DEADLINE_PASSED)

        assertEquals(1, escalations().size)
    }

    @Test
    fun disarmingInTimeStillCancelsAnAlarmThatRacedIt() {
        coordinator().challengeOpened(deadlineElapsedRealtime = 40_000)
        EscalationWorker.enqueue(context, BreachReason.DEADLINE_PASSED, token = 40_000)

        coordinator().standDown()

        assertEquals(WorkInfo.State.CANCELLED, escalations().single().state)
    }

    @Test
    fun disarmingInTimeRecallsABreachAlreadyHandedToThePhone() {
        coordinator().challengeOpened(deadlineElapsedRealtime = 40_000)
        runBlocking {
            PhoneHandoffs(context).handOver(RelayedBreach(40_000, 1_000, "Help.")) {}
        }

        coordinator().standDown()

        val recalls = WorkManager.getInstance(context).getWorkInfosForUniqueWork("halotap-recall-40000").get()
        assertEquals(1, recalls.size, "no recall was sent to the phone")
    }

    @Test
    fun anOrdinaryDisarmSendsNoRecall() {
        coordinator().challengeOpened(deadlineElapsedRealtime = 40_000)

        coordinator().standDown()

        assertEquals(emptyList(), escalations())
    }

    @Test
    fun theResultShownIsTheOpenBreachsNotAnEarlierOnes() = runBlocking {
        useWorkers(sendsAtOnce)
        coordinator().challengeOpened(deadlineElapsedRealtime = 40_000)
        coordinator().breachNow(BreachReason.WRONG_SECRET)
        coordinator().alertCleared()

        coordinator().challengeOpened(deadlineElapsedRealtime = 90_000)
        coordinator().breachNow(BreachReason.DEADLINE_PASSED)

        val shown = withTimeout(timeMillis = 5_000) {
            coordinator().summaries().first { it != null }
        }
        assertEquals("sent 90000", shown)
    }
}
