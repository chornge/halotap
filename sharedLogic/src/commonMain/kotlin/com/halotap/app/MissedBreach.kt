package com.halotap.app

/** What to do when the app comes back and finds a challenge it never resolved. */
enum class MissedBreachAction {
    /** Recent enough that the alert still means something. */
    ESCALATE,

    /**
     * Too long ago, or the clock reset so the age is unknowable: tell the user it was missed
     * rather than alerting contacts.
     */
    NOTIFY_ONLY,

    NOTHING,
}

/**
 * What a relaunch owes a challenge that was left open, since watchOS cannot guarantee a relaunch
 * at the deadline. Time must come from the [StandbySession.CLOCK_CONTRACT] clock.
 */
object MissedBreach {

    /** How late an escalation may still be sent; later alerts teach contacts to ignore them. */
    const val MAX_LATE_ESCALATION_MILLIS: Long = 2 * 60 * 1000

    fun actionFor(
        openDeadlineMillis: Long,
        handledDeadlineMillis: Long,
        nowMillis: Long,
        maxLateMillis: Long = MAX_LATE_ESCALATION_MILLIS,
    ): MissedBreachAction = when {
        openDeadlineMillis == 0L || openDeadlineMillis == handledDeadlineMillis ->
            MissedBreachAction.NOTHING

        // Still live, or the clock reset and the elapsed time is unknowable.
        openDeadlineMillis > nowMillis -> MissedBreachAction.NOTHING

        nowMillis - openDeadlineMillis <= maxLateMillis -> MissedBreachAction.ESCALATE

        else -> MissedBreachAction.NOTIFY_ONLY
    }
}
