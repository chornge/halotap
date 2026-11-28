package com.halotap.app

import com.halotap.app.settings.StandDownPenaltyStore

/**
 * Asks for the current PIN before the PIN or the duress code is changed. Without it, anyone
 * holding the unlocked watch could set codes of their own and defeat the duress code on the next
 * walk.
 *
 * Wrong entries add to the alert screen's persisted, doubling wait, so guessing here is no
 * cheaper than guessing there. The duress code does not open it, as it does not stand an alert
 * down.
 */
class CodeGate(
    private val secret: DisarmSecret,
    private val penalties: StandDownPenaltyStore,
) {

    /** How long before another entry will be looked at; zero when it will. */
    fun waitMillis(nowMillis: Long): Long =
        (StandbySession.standDownReadyAt(penalties.loadReadyAtMillis(), nowMillis) - nowMillis)
            .coerceAtLeast(minimumValue = 0L)

    /** True when [entry] is the current PIN. An entry made during the wait is not looked at. */
    fun unlock(entry: String, nowMillis: Long): Boolean {
        if (waitMillis(nowMillis) > 0) return false

        if (secret.matches(entry)) {
            penalties.save(failures = 0, readyAtMillis = 0L)
            return true
        }

        val failures = penalties.loadFailures() + 1
        val readyAt = nowMillis + StandbySession.penaltyMillis(failures)
        penalties.save(failures = failures, readyAtMillis = readyAt)
        return false
    }
}
