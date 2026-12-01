package com.halotap.app

import com.halotap.app.settings.StandDownPenaltyStore

enum class CodeGateResult {
    OPENED,

    /**
     * The duress code. The caller must look exactly as if [OPENED], while hiding anything that
     * would reveal an alert or a duress code, and must save nothing.
     */
    DECOY,

    REFUSED,
}

/** Shares the alert screen's penalty store, so guessing here is no cheaper than there. */
class CodeGate(
    private val secret: DisarmSecret,
    private val duressSecret: DisarmSecret?,
    private val penalties: StandDownPenaltyStore,
) {

    fun waitMillis(nowMillis: Long): Long =
        (StandbySession.standDownReadyAt(penalties.loadReadyAtMillis(), nowMillis) - nowMillis)
            .coerceAtLeast(minimumValue = 0L)

    fun unlock(entry: String, nowMillis: Long): CodeGateResult {
        if (waitMillis(nowMillis) > 0) return CodeGateResult.REFUSED

        // The duress code resets the penalty too: a difference in the next wait would give it away.
        val result = when {
            secret.matches(entry) -> CodeGateResult.OPENED
            duressSecret?.matches(entry) == true -> CodeGateResult.DECOY
            else -> null
        }
        if (result != null) {
            penalties.save(failures = 0, readyAtMillis = 0L)
            return result
        }

        val failures = penalties.loadFailures() + 1
        val readyAt = nowMillis + StandbySession.penaltyMillis(failures)
        penalties.save(failures = failures, readyAtMillis = readyAt)
        return CodeGateResult.REFUSED
    }
}
