package com.halotap.app

import com.halotap.app.settings.StandDownPenaltyStore

/** Shares the alert screen's penalty store, so guessing here is no cheaper than there. */
class CodeGate(
    private val secret: DisarmSecret,
    private val penalties: StandDownPenaltyStore,
) {

    fun waitMillis(nowMillis: Long): Long =
        (StandbySession.standDownReadyAt(penalties.loadReadyAtMillis(), nowMillis) - nowMillis)
            .coerceAtLeast(minimumValue = 0L)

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
