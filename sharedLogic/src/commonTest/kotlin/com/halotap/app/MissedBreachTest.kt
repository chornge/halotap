package com.halotap.app

import kotlin.test.Test
import kotlin.test.assertEquals

class MissedBreachTest {

    private fun action(
        open: Long = 0,
        handled: Long = 0,
        now: Long = 100_000,
    ) = MissedBreach.actionFor(open, handled, now)

    @Test
    fun nothingOpenMeansNothingToDo() {
        assertEquals(MissedBreachAction.NOTHING, action())
    }

    @Test
    fun anAlreadyHandledBreachIsNotSentTwice() {
        assertEquals(MissedBreachAction.NOTHING, action(open = 50_000, handled = 50_000))
    }

    @Test
    fun aDeadlineStillInTheFutureIsLeftAlone() {
        assertEquals(MissedBreachAction.NOTHING, action(open = 150_000, now = 100_000))
    }

    @Test
    fun aRecentlyMissedBreachEscalates() {
        assertEquals(MissedBreachAction.ESCALATE, action(open = 99_000, now = 100_000))
    }

    @Test
    fun aBreachMissedLongAgoOnlyNotifies() {
        val longAgo = 100_000L - MissedBreach.MAX_LATE_ESCALATION_MILLIS - 1
        assertEquals(MissedBreachAction.NOTIFY_ONLY, action(open = longAgo, now = 100_000))
    }

    @Test
    fun theBoundaryItselfStillEscalates() {
        val exactly = 100_000L - MissedBreach.MAX_LATE_ESCALATION_MILLIS
        assertEquals(MissedBreachAction.ESCALATE, action(open = exactly, now = 100_000))
    }

    @Test
    fun aClockResetIsNotTreatedAsRecent() {
        // After a reboot the monotonic clock restarts, so the stored deadline is ahead of now.
        assertEquals(MissedBreachAction.NOTHING, action(open = 900_000, now = 1_000))
    }

    @Test
    fun aDifferentHandledTokenDoesNotSuppressANewBreach() {
        assertEquals(MissedBreachAction.ESCALATE, action(open = 99_000, handled = 42, now = 100_000))
    }

    // Why nowMillis must count time spent asleep: a clock that stops during suspend misreads both
    // cases below.

    @Test
    fun aClockThatStoppedWhileAsleepReadsAMissedBreachAsStillLive() {
        // The watch suspends two seconds into the challenge and a hundred seconds pass; a stopped
        // clock still sees the deadline ahead, so nobody is alerted.
        assertEquals(
            MissedBreachAction.NOTHING,
            action(open = 10_000, now = 2_000),
        )

        // The same moment, read from a clock that counted the sleep.
        assertEquals(
            MissedBreachAction.ESCALATE,
            action(open = 10_000, now = 100_000),
        )
    }

    @Test
    fun aClockThatStoppedWhileAsleepAlsoMisreadsHowLateABreachIs() {
        // Ten minutes after the deadline, a stopped clock that caught only thirty seconds of it
        // reads the breach as inside the window.
        assertEquals(
            MissedBreachAction.ESCALATE,
            action(open = 10_000, now = 40_000),
        )

        // The same breach, read from a clock that counted the sleep.
        assertEquals(
            MissedBreachAction.NOTIFY_ONLY,
            action(open = 10_000, now = 10_000 + 10 * 60 * 1000),
        )
    }
}
