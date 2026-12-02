package com.halotap.app

import com.halotap.app.escalation.BreachMessages
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StandbySessionTest {

    private fun session(
        pin: String = "1234",
        maxAttempts: Int = StandbySession.DEFAULT_MAX_ATTEMPTS,
        graceMillis: Long = 10_000,
    ) = StandbySession(DisarmSecret.ofPin(pin), maxAttempts, graceMillis)

    @Test
    fun holdThenCorrectPinDisarms() {
        val session = session()
        assertEquals(StandbyState.Armed(heldSinceMillis = 0), session.hold(nowMillis = 0))
        assertEquals(
            StandbyState.Challenge(attemptsRemaining = 2, deadlineMillis = 15_000),
            session.release(nowMillis = 5_000),
        )
        assertEquals(StandbyState.Disarmed, session.submit("1234", nowMillis = 5_001))
    }

    @Test
    fun twoTriesIsTheDefaultAndTheSecondWrongOneBreaches() {
        assertEquals(2, StandbySession.DEFAULT_MAX_ATTEMPTS)

        val session = session()
        session.hold(nowMillis = 0)
        session.release(nowMillis = 0)

        val afterFirst = session.submit("0000", nowMillis = 1)
        assertEquals(1, (afterFirst as StandbyState.Challenge).attemptsRemaining)
        assertEquals(StandbyState.Breached(BreachReason.WRONG_SECRET), session.submit("0000", nowMillis = 2))
    }

    @Test
    fun aWrongEntryRestartsTheDeadline() {
        val session = session(graceMillis = 10_000)
        session.hold(nowMillis = 0)
        session.release(nowMillis = 0)

        // Eight seconds gone, so the original window had two left. The retry gets a full ten.
        val retry = session.submit("0000", nowMillis = 8_000) as StandbyState.Challenge
        assertEquals(18_000, retry.deadlineMillis)

        // This instant would have breached the old deadline.
        assertTrue(session.tick(nowMillis = 10_001) is StandbyState.Challenge)
        assertEquals(StandbyState.Disarmed, session.submit("1234", nowMillis = 17_999))
    }

    @Test
    fun theRestartedDeadlineStillExpires() {
        val session = session(graceMillis = 10_000)
        session.hold(nowMillis = 0)
        session.release(nowMillis = 0)
        session.submit("0000", nowMillis = 1_000)

        assertEquals(StandbyState.Breached(BreachReason.DEADLINE_PASSED), session.tick(nowMillis = 11_000))
    }

    @Test
    fun silenceUntilTheDeadlineBreaches() {
        val session = session(graceMillis = 10_000)
        session.hold(nowMillis = 0)
        session.release(nowMillis = 0)

        assertTrue(session.tick(nowMillis = 9_999) is StandbyState.Challenge)
        assertEquals(StandbyState.Breached(BreachReason.DEADLINE_PASSED), session.tick(nowMillis = 10_000))
    }

    @Test
    fun aCorrectPinAfterTheDeadlineIsRefused() {
        val session = session(graceMillis = 1_000)
        session.hold(nowMillis = 0)
        session.release(nowMillis = 0)

        assertEquals(
            StandbyState.Breached(BreachReason.DEADLINE_PASSED),
            session.submit("1234", nowMillis = 1_000),
        )
    }

    @Test
    fun submittingOutsideAChallengeDoesNothing() {
        val session = session()
        assertEquals(StandbyState.Idle, session.submit("1234", nowMillis = 0))

        session.hold(nowMillis = 0)
        assertEquals(StandbyState.Armed(heldSinceMillis = 0), session.submit("1234", nowMillis = 1))
    }

    @Test
    fun breachedIsTerminalUntilReset() {
        val session = session(maxAttempts = 1)
        session.hold(nowMillis = 0)
        session.release(nowMillis = 0)
        assertEquals(StandbyState.Breached(BreachReason.WRONG_SECRET), session.submit("9999", nowMillis = 1))

        val breached = StandbyState.Breached(BreachReason.WRONG_SECRET)
        assertEquals(breached, session.hold(nowMillis = 2))
        assertEquals(breached, session.submit("1234", nowMillis = 3))
        assertEquals(StandbyState.Idle, session.reset())
    }

    @Test
    fun heldDurationIsOnlyMeaningfulWhileArmed() {
        val session = session()
        assertNull(session.heldDurationMillis(nowMillis = 100))

        session.hold(nowMillis = 100)
        assertEquals(400, session.heldDurationMillis(nowMillis = 500))

        session.release(nowMillis = 500)
        assertNull(session.heldDurationMillis(nowMillis = 600))
    }

    @Test
    fun patternsAndPinsAreInterchangeable() {
        val secret = DisarmSecret.ofPattern(listOf(0, 3, 6, 7))
        val session = StandbySession(secret)
        session.hold(nowMillis = 0)
        session.release(nowMillis = 0)

        val entry = DisarmSecret.encodePatternEntry(listOf(0, 3, 6, 7))
        assertEquals(StandbyState.Disarmed, session.submit(entry, nowMillis = 1))
    }

    @Test
    fun secretsRejectUnusableInput() {
        assertFailsWith<IllegalArgumentException> { DisarmSecret.ofPin("123") }
        assertFailsWith<IllegalArgumentException> { DisarmSecret.ofPin("12a4") }
        assertFailsWith<IllegalArgumentException> { DisarmSecret.ofPattern(listOf(0, 1)) }
        assertFailsWith<IllegalArgumentException> { DisarmSecret.ofPattern(listOf(0, 0, 1, 2)) }
    }

    @Test
    fun matchingIsExact() {
        val secret = DisarmSecret.ofPin("1234")
        assertTrue(secret.matches("1234"))
        assertFalse(secret.matches("12345"))
        assertFalse(secret.matches("123"))
        assertFalse(secret.matches(""))
    }

    @Test
    fun sessionsRejectUnusableConfiguration() {
        val secret = DisarmSecret.ofPin("1234")
        assertFailsWith<IllegalArgumentException> { StandbySession(secret, maxAttempts = 0) }
        assertFailsWith<IllegalArgumentException> { StandbySession(secret, graceMillis = 0) }
        assertFailsWith<IllegalArgumentException> { StandbySession(secret, interruptedGraceMillis = 0) }
    }
}

class ArmedRestoreTest {

    private fun session() = StandbySession(DisarmSecret.ofPin("1234"))

    private val grace = StandbySession.DEFAULT_INTERRUPTED_GRACE_MILLIS

    @Test
    fun restoringPutsTheSessionBackOnWatchButInterrupted() {
        val session = session()

        val restored = session.restoreArmed(
            heldSinceMillis = 5_000,
            openDeadlineMillis = 0,
            handledDeadlineMillis = 0,
            nowMillis = 6_000,
        )

        assertEquals(
            StandbyState.Armed(heldSinceMillis = 5_000, deadlineMillis = 6_000 + grace),
            restored,
        )
        assertEquals(1_000, session.heldDurationMillis(nowMillis = 6_000))
    }

    @Test
    fun theDeadlineHandedToTheSystemBeforeTheTeardownIsKept() {
        val session = session()

        val restored = session.restoreArmed(
            heldSinceMillis = 0,
            openDeadlineMillis = 200_000,
            handledDeadlineMillis = 0,
            nowMillis = 60_000,
        )

        assertEquals(200_000, (restored as StandbyState.Armed).deadlineMillis)
    }

    @Test
    fun aHandledDeadlineBelongsToAnEarlierBreachNotThisHold() {
        val session = session()

        val restored = session.restoreArmed(
            heldSinceMillis = 50_000,
            openDeadlineMillis = 40_000,
            handledDeadlineMillis = 40_000,
            nowMillis = 60_000,
        )

        assertEquals(60_000 + grace, (restored as StandbyState.Armed).deadlineMillis)
    }

    @Test
    fun aDeadlineThatPassedWhileTheAppWasGoneIsLeftToTheSystem() {
        val session = session()

        val restored = session.restoreArmed(
            heldSinceMillis = 0,
            openDeadlineMillis = 50_000,
            handledDeadlineMillis = 0,
            nowMillis = 60_000,
        )

        assertEquals(StandbyState.Idle, restored)
    }

    @Test
    fun aDeadlineTooFarAheadIsAnOlderBootsAndIsReplaced() {
        val session = session()

        val restored = session.restoreArmed(
            heldSinceMillis = 1_000,
            openDeadlineMillis = 90_000_000,
            handledDeadlineMillis = 0,
            nowMillis = 2_000,
        )

        assertEquals(2_000 + grace, (restored as StandbyState.Armed).deadlineMillis)
    }

    @Test
    fun aStaleMarkerMustNotDragASessionBackwards() {
        val session = session()
        session.hold(nowMillis = 0)
        val challenge = session.release(nowMillis = 0)

        assertEquals(
            challenge,
            session.restoreArmed(
                heldSinceMillis = 0,
                openDeadlineMillis = 0,
                handledDeadlineMillis = 0,
                nowMillis = 0,
            ),
        )
    }

    @Test
    fun aMarkerFromBeforeARebootIsNotUsable() {
        // The monotonic clock resets on reboot, so a saved value ahead of now means a restart.
        assertFalse(StandbySession.isArmedMarkerUsable(savedSinceMillis = 900_000, nowMillis = 1_000))
    }

    @Test
    fun aMarkerOlderThanTheWindowIsNotUsable() {
        val hour = StandbySession.MAX_RESTORE_AGE_MILLIS
        assertTrue(StandbySession.isArmedMarkerUsable(0, nowMillis = hour))
        assertFalse(StandbySession.isArmedMarkerUsable(0, nowMillis = hour + 1))
    }

    @Test
    fun aFreshMarkerIsUsable() {
        assertTrue(StandbySession.isArmedMarkerUsable(savedSinceMillis = 1_000, nowMillis = 181_000))
    }
}

class DuressCodeTest {

    private fun session(
        pin: String = "1234",
        duress: String? = "9876",
    ) = StandbySession(
        secret = DisarmSecret.ofPin(pin),
        duressSecret = duress?.let(DisarmSecret::ofPin),
    )

    private fun StandbySession.challenge() {
        hold(nowMillis = 0)
        release(nowMillis = 0)
    }

    @Test
    fun theDuressCodeBreachesWithItsOwnReason() {
        val session = session()
        session.challenge()

        assertEquals(
            StandbyState.Breached(BreachReason.DURESS),
            session.submit("9876", nowMillis = 1),
        )
    }

    @Test
    fun theDuressCodeIsIndistinguishableFromTheOutside() {
        val disarmed = session().apply { challenge() }.submit("1234", nowMillis = 1)
        val duressed = session().apply { challenge() }.submit("9876", nowMillis = 1)

        assertEquals(StandbyState.Disarmed, disarmed)
        assertEquals(StandbyState.Breached(BreachReason.DURESS), duressed)
    }

    @Test
    fun aDuressEntryDoesNotBurnAnAttempt() {
        val session = session()
        session.challenge()
        session.submit("9876", nowMillis = 1)

        assertEquals(StandbyState.Breached(BreachReason.DURESS), session.state)
    }

    @Test
    fun aWrongCodeIsStillJustAWrongCode() {
        val session = session()
        session.challenge()

        val afterFirst = session.submit("0000", nowMillis = 1)
        assertEquals(1, (afterFirst as StandbyState.Challenge).attemptsRemaining)
    }

    @Test
    fun duressIsOptional() {
        val session = session(duress = null)
        session.challenge()

        // With none configured, a would-be duress code is simply wrong.
        assertTrue(session.submit("9876", nowMillis = 1) is StandbyState.Challenge)
    }

    @Test
    fun aDuressCodeEqualToTheDisarmCodeIsRefused() {
        assertFailsWith<IllegalArgumentException> {
            StandbySession(
                secret = DisarmSecret.ofPin("1234"),
                duressSecret = DisarmSecret.ofPin("1234"),
            )
        }
    }

    @Test
    fun theDuressMessageSaysWhatIsHappening() {
        val message = BreachMessages.default(BreachReason.DURESS)
        assertTrue(message.contains("duress"))
        assertTrue(message.contains("forced"))
    }
}

class StandDownTest {

    private fun breached(): StandbySession {
        val session = StandbySession(
            secret = DisarmSecret.ofPin("1234"),
            duressSecret = DisarmSecret.ofPin("9876"),
        )
        session.hold(nowMillis = 0)
        session.release(nowMillis = 0)
        session.submit("0000", nowMillis = 1)
        session.submit("0000", nowMillis = 2)
        return session
    }

    @Test
    fun theCorrectSecretClearsABreach() {
        val session = breached()
        assertIs<StandbyState.Breached>(session.state)

        assertEquals(StandbyState.Idle, session.clearBreach("1234", nowMillis = 100))
    }

    @Test
    fun aWrongCodeLeavesTheBreachStanding() {
        val session = breached()
        assertIs<StandbyState.Breached>(session.clearBreach("0000", nowMillis = 100))
    }

    @Test
    fun theDuressCodeDoesNotClearABreach() {
        val session = breached()
        assertIs<StandbyState.Breached>(session.clearBreach("9876", nowMillis = 100))
    }

    @Test
    fun standingDownDoesNothingOutsideABreach() {
        val session = StandbySession(DisarmSecret.ofPin("1234"))
        assertEquals(StandbyState.Idle, session.clearBreach("1234", nowMillis = 100))

        session.hold(nowMillis = 0)
        assertEquals(StandbyState.Armed(heldSinceMillis = 0), session.clearBreach("1234", nowMillis = 100))
    }

    @Test
    fun aClearedSessionCanArmAgain() {
        val session = breached()
        session.clearBreach("1234", nowMillis = 100)

        assertEquals(StandbyState.Armed(heldSinceMillis = 5), session.hold(nowMillis = 5))
    }
}

class RemainingTimeTest {

    private fun challenging(): StandbySession {
        val session = StandbySession(DisarmSecret.ofPin("1234"))
        session.hold(nowMillis = 0)
        session.release(nowMillis = 0)
        return session
    }

    @Test
    fun theWholeWindowIsLeftWhenTheChallengeOpens() {
        val session = challenging()

        assertEquals(10_000L, session.remainingMillis(nowMillis = 0))
        assertEquals(1.0, session.remainingFraction(nowMillis = 0))
    }

    @Test
    fun itDrainsWithTheClock() {
        val session = challenging()

        assertEquals(7_500L, session.remainingMillis(nowMillis = 2_500))
        assertEquals(0.5, session.remainingFraction(nowMillis = 5_000))
    }

    @Test
    fun itStopsAtEmptyRatherThanGoingNegative() {
        val session = challenging()

        assertEquals(0L, session.remainingMillis(nowMillis = 10_000))
        assertEquals(0.0, session.remainingFraction(nowMillis = 30_000))
    }

    @Test
    fun aWrongEntryRefillsIt() {
        val session = challenging()
        session.submit("0000", nowMillis = 9_000)

        assertEquals(1.0, session.remainingFraction(nowMillis = 9_000))
        assertEquals(10_000L, session.remainingMillis(nowMillis = 9_000))
    }

    @Test
    fun aClockThatJumpsBackwardsCannotPromiseMoreThanTheWindow() {
        val session = challenging()

        assertEquals(10_000L, session.remainingMillis(nowMillis = -5_000))
        assertEquals(1.0, session.remainingFraction(nowMillis = -5_000))
    }

    @Test
    fun thereIsNothingToShowOutsideAChallenge() {
        val session = StandbySession(DisarmSecret.ofPin("1234"))
        assertEquals(0L, session.remainingMillis(nowMillis = 0))

        session.hold(nowMillis = 0)
        assertEquals(0.0, session.remainingFraction(nowMillis = 0))

        session.release(nowMillis = 0)
        session.submit("1234", nowMillis = 1)
        assertEquals(0.0, session.remainingFraction(nowMillis = 1))
    }

    @Test
    fun aCustomWindowScalesTheFraction() {
        val session = StandbySession(DisarmSecret.ofPin("1234"), graceMillis = 30_000)
        session.hold(nowMillis = 0)
        session.release(nowMillis = 0)

        assertEquals(0.5, session.remainingFraction(nowMillis = 15_000))
    }
}

class StandDownDelayTest {

    private fun breached(): StandbySession {
        val session = StandbySession(DisarmSecret.ofPin("1234"))
        session.hold(nowMillis = 0)
        session.release(nowMillis = 0)
        session.submit("0000", nowMillis = 1)
        session.submit("0000", nowMillis = 2)
        return session
    }

    @Test
    fun thereIsNoWaitBeforeTheFirstTry() {
        assertEquals(0L, breached().standDownDelayMillis(nowMillis = 2))
    }

    @Test
    fun aWrongCodeBuysAWait() {
        val session = breached()
        session.clearBreach("0000", nowMillis = 10)

        assertEquals(2_000L, session.standDownDelayMillis(nowMillis = 10))
        assertEquals(1_500L, session.standDownDelayMillis(nowMillis = 510))
    }

    @Test
    fun evenTheRightCodeIsRefusedDuringTheWait() {
        val session = breached()
        session.clearBreach("0000", nowMillis = 10)

        assertIs<StandbyState.Breached>(session.clearBreach("1234", nowMillis = 500))
        assertEquals(StandbyState.Idle, session.clearBreach("1234", nowMillis = 2_010))
    }

    @Test
    fun theWaitDoublesWithEachWrongCode() {
        val session = breached()

        session.clearBreach("0000", nowMillis = 0)
        assertEquals(2_000L, session.standDownDelayMillis(nowMillis = 0))

        session.clearBreach("0000", nowMillis = 2_000)
        assertEquals(4_000L, session.standDownDelayMillis(nowMillis = 2_000))

        session.clearBreach("0000", nowMillis = 6_000)
        assertEquals(8_000L, session.standDownDelayMillis(nowMillis = 6_000))
    }

    @Test
    fun theWaitStopsGrowingAtAMinute() {
        // Without the ceiling, fifty doublings would overflow to a negative wait.
        val session = breached()
        var now = 0L
        repeat(times = 50) {
            session.clearBreach("0000", nowMillis = now)
            now += session.standDownDelayMillis(nowMillis = now)
        }

        session.clearBreach("0000", nowMillis = now)
        assertEquals(60_000L, session.standDownDelayMillis(nowMillis = now))
    }

    @Test
    fun aSuccessfulStandDownForgetsTheWrongOnes() {
        val session = breached()
        session.clearBreach("0000", nowMillis = 0)
        session.clearBreach("1234", nowMillis = 2_000)

        assertEquals(0L, session.standDownDelayMillis(nowMillis = 2_000))
    }

    @Test
    fun theDuressCodeAlsoBuysAWait() {
        val session = StandbySession(
            secret = DisarmSecret.ofPin("1234"),
            duressSecret = DisarmSecret.ofPin("9876"),
        )
        session.hold(nowMillis = 0)
        session.release(nowMillis = 0)
        session.submit("0000", nowMillis = 1)
        session.submit("0000", nowMillis = 2)

        assertIs<StandbyState.Breached>(session.clearBreach("9876", nowMillis = 10))
        assertEquals(2_000L, session.standDownDelayMillis(nowMillis = 10))
    }
}

/** A call, a dialog or the screen turning off takes the hold away without the user letting go. */
class InterruptedHoldTest {

    private val grace = StandbySession.DEFAULT_INTERRUPTED_GRACE_MILLIS

    private fun armed(): StandbySession =
        StandbySession(DisarmSecret.ofPin("1234")).also { it.hold(nowMillis = 0) }

    @Test
    fun anInterruptionStartsADeadlineInsteadOfAChallenge() {
        val session = armed()

        assertEquals(
            StandbyState.Armed(heldSinceMillis = 0, deadlineMillis = 1_000 + grace),
            session.interrupt(nowMillis = 1_000),
        )
        assertEquals(1_000 + grace, session.deadlineMillis())
    }

    @Test
    fun aSecondInterruptionDoesNotPushTheDeadlineOut() {
        val session = armed()
        session.interrupt(nowMillis = 1_000)

        session.interrupt(nowMillis = 2_000)

        assertEquals(1_000 + grace, session.deadlineMillis())
    }

    @Test
    fun silenceUntilTheDeadlineBreaches() {
        val session = armed()
        session.interrupt(nowMillis = 0)

        assertIs<StandbyState.Armed>(session.tick(nowMillis = grace - 1))
        assertEquals(StandbyState.Breached(BreachReason.DEADLINE_PASSED), session.tick(nowMillis = grace))
    }

    @Test
    fun holdingAgainInTimeResumesTheHold() {
        val session = armed()
        session.interrupt(nowMillis = 0)

        assertEquals(StandbyState.Armed(heldSinceMillis = 0), session.hold(nowMillis = 60_000))
        assertNull(session.deadlineMillis())
        assertIs<StandbyState.Armed>(session.tick(nowMillis = grace * 10))
    }

    @Test
    fun holdingAgainTooLateBreaches() {
        val session = armed()
        session.interrupt(nowMillis = 0)

        assertEquals(StandbyState.Breached(BreachReason.DEADLINE_PASSED), session.hold(nowMillis = grace))
    }

    @Test
    fun lettingGoAfterComingBackOpensTheUsualChallenge() {
        val session = armed()
        session.interrupt(nowMillis = 0)

        assertEquals(
            StandbyState.Challenge(attemptsRemaining = 2, deadlineMillis = 70_000),
            session.release(nowMillis = 60_000),
        )
    }

    @Test
    fun interruptingOutsideAHoldDoesNothing() {
        val session = StandbySession(DisarmSecret.ofPin("1234"))
        assertEquals(StandbyState.Idle, session.interrupt(nowMillis = 0))

        session.hold(nowMillis = 0)
        val challenge = session.release(nowMillis = 0)
        assertEquals(challenge, session.interrupt(nowMillis = 1))
    }

    @Test
    fun theCountdownNeverShowsMoreThanTheFullWindow() {
        val session = armed()
        session.interrupt(nowMillis = 10_000)

        assertEquals(grace, session.interruptedRemainingMillis(nowMillis = 0))
        assertEquals(grace - 5_000, session.interruptedRemainingMillis(nowMillis = 15_000))
        assertEquals(0, session.interruptedRemainingMillis(nowMillis = 10_000 + grace + 1))
    }

    @Test
    fun aWrongPinMovesTheDeadlineThatMustBeHandedToTheSystem() {
        val session = armed()
        session.release(nowMillis = 0)
        assertEquals(10_000, session.deadlineMillis())

        session.submit("0000", nowMillis = 4_000)

        assertEquals(14_000, session.deadlineMillis())
    }
}

/** An unbroken hold has no deadline, so a crash mid-hold would otherwise send nothing. */
class HoldLeaseTest {

    private val grace = StandbySession.DEFAULT_INTERRUPTED_GRACE_MILLIS

    private fun session() = StandbySession(DisarmSecret.ofPin("1234"))

    @Test
    fun anUnbrokenHoldLeasesTheSameWaitAnInterruptionGets() {
        val session = session()
        session.hold(nowMillis = 0)

        assertEquals(60_000 + grace, session.holdLeaseMillis(nowMillis = 60_000))
    }

    @Test
    fun theLeaseIsNeverADeadlineTheSessionActsOnItself() {
        val session = session()
        session.hold(nowMillis = 0)

        assertNull(session.deadlineMillis())
        assertIs<StandbyState.Armed>(session.tick(nowMillis = grace * 10))
    }

    @Test
    fun nothingIsLeasedOnceThereIsARealDeadline() {
        val interrupted = session().also { it.hold(nowMillis = 0); it.interrupt(nowMillis = 1_000) }
        val challenged = session().also { it.hold(nowMillis = 0); it.release(nowMillis = 1_000) }

        assertNull(interrupted.holdLeaseMillis(nowMillis = 2_000))
        assertNull(challenged.holdLeaseMillis(nowMillis = 2_000))
    }

    @Test
    fun nothingIsLeasedWhileIdle() {
        assertNull(session().holdLeaseMillis(nowMillis = 0))
    }

    @Test
    fun aRestoredLeaseComesBackAsAHoldToResume() {
        val before = session()
        before.hold(nowMillis = 0)
        val lease = before.holdLeaseMillis(nowMillis = 60_000)!!

        val after = session()
        after.restoreArmed(
            heldSinceMillis = 0,
            openDeadlineMillis = lease,
            handledDeadlineMillis = 0,
            nowMillis = 90_000,
        )

        assertEquals(StandbyState.Armed(heldSinceMillis = 0, deadlineMillis = lease), after.state)
    }
}
