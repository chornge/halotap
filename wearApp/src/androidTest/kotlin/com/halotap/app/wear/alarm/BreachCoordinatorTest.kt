package com.halotap.app.wear.alarm

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import com.halotap.app.PowerLoss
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
        context.getSharedPreferences(BreachTokens.PREFERENCES, Context.MODE_PRIVATE)
            .edit().clear().commit()
    }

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
}
