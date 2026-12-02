package com.halotap.app.escalation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class EscalationVerdictTest {

    private fun attempt(id: String, outcome: EscalationOutcome) = EscalationAttempt(id, outcome)

    private fun verdict(
        vararg outcomes: EscalationOutcome,
        runAttemptCount: Int = 0,
        maxRetries: Int = EscalationVerdicts.DEFAULT_MAX_RETRIES,
    ) = EscalationVerdicts.verdictFor(
        attempts = outcomes.mapIndexed { index, outcome -> attempt("channel$index", outcome) },
        runAttemptCount = runAttemptCount,
        maxRetries = maxRetries,
    )

    @Test
    fun aBreachIsNotEscalatedTwice() {
        assertTrue(EscalationVerdicts.isAlreadyHandled(token = 5_000, handledToken = 5_000))
    }

    @Test
    fun aFreshBreachIsNotMistakenForTheLastOne() {
        assertFalse(EscalationVerdicts.isAlreadyHandled(token = 6_000, handledToken = 5_000))
    }

    @Test
    fun noOpenBreachCanNeverCountAsHandled() {
        assertFalse(EscalationVerdicts.isAlreadyHandled(token = 0, handledToken = 0))
    }

    @Test
    fun aConfirmedDeliveryIsDone() {
        assertEquals(EscalationVerdict.DONE, verdict(EscalationOutcome.Delivered))
    }

    @Test
    fun oneChannelGettingThroughDoesNotEndTheRetriesOfAnother() {
        assertEquals(
            EscalationVerdict.RETRY,
            verdict(EscalationOutcome.Failed("no service"), EscalationOutcome.Delivered),
        )
    }

    @Test
    fun contactsNotYetReachedAreRetried() {
        assertEquals(
            EscalationVerdict.RETRY,
            verdict(EscalationOutcome.Partial(setOf("+15550001"), "Grace: no service")),
        )
    }

    @Test
    fun onceTheRetriesAreSpentAnAlertThatGotOutIsDone() {
        assertEquals(
            EscalationVerdict.DONE,
            verdict(
                EscalationOutcome.Failed("no service"),
                EscalationOutcome.Delivered,
                runAttemptCount = 5,
                maxRetries = 5,
            ),
        )
        assertEquals(
            EscalationVerdict.DONE,
            verdict(
                EscalationOutcome.Partial(setOf("+15550001"), "Grace: no service"),
                runAttemptCount = 5,
                maxRetries = 5,
            ),
        )
    }

    @Test
    fun settingsThatCouldNotBeReadAreRetried() {
        assertEquals(
            EscalationVerdict.RETRY,
            verdict(outcomeGiven(EscalationOutcome.NotConfigured, settingsUnreadable = true)),
        )
    }

    @Test
    fun eachRetryWaitsTwiceAsLongAsTheOneBefore() {
        assertEquals(
            listOf(30_000L, 60_000L, 120_000L, 240_000L, 480_000L),
            (0..4).map(EscalationVerdicts::retryDelayMillis),
        )
    }

    @Test
    fun anUnconfirmedHandOffIsNotRetried() {
        assertEquals(
            EscalationVerdict.DONE,
            verdict(EscalationOutcome.Unconfirmed("handed to the radio")),
        )
    }

    @Test
    fun nothingConfiguredIsNotWorthRetrying() {
        assertEquals(
            EscalationVerdict.DONE,
            verdict(EscalationOutcome.NotConfigured, EscalationOutcome.NotConfigured),
        )
    }

    @Test
    fun aBreachWithNoChannelsAtAllIsDone() {
        assertEquals(EscalationVerdict.DONE, verdict())
    }

    @Test
    fun aRealFailureIsRetried() {
        assertEquals(EscalationVerdict.RETRY, verdict(EscalationOutcome.Failed("no service")))
    }

    @Test
    fun aFailureAlongsideAnUnconfiguredChannelIsStillRetried() {
        assertEquals(
            EscalationVerdict.RETRY,
            verdict(EscalationOutcome.NotConfigured, EscalationOutcome.Failed("no service")),
        )
    }

    @Test
    fun theLadderGivesUpOnceTheRetriesAreSpent() {
        assertEquals(
            EscalationVerdict.GIVE_UP,
            verdict(EscalationOutcome.Failed("no service"), runAttemptCount = 5, maxRetries = 5),
        )
    }

    @Test
    fun theLastRetryIsStillTaken() {
        // runAttemptCount is zero on the first run, so the final retry is at maxRetries - 1.
        assertEquals(
            EscalationVerdict.RETRY,
            verdict(EscalationOutcome.Failed("no service"), runAttemptCount = 4, maxRetries = 5),
        )
    }

    @Test
    fun aDeliveryIsNeverOverriddenByAnExhaustedLadder() {
        assertEquals(
            EscalationVerdict.DONE,
            verdict(EscalationOutcome.Delivered, runAttemptCount = 99, maxRetries = 5),
        )
    }
}
