package com.halotap.app.escalation

enum class EscalationVerdict {

    /** Something got out, or there was nothing configured to send. */
    DONE,

    RETRY,

    /** Nothing got out and the retries are spent: report it and stop. */
    GIVE_UP,
}

/** Whether a breach has already been dealt with, and whether a failed send is worth repeating. */
object EscalationVerdicts {

    /** Retries after the first run, not total runs: `runAttemptCount` is zero on the first run. */
    const val DEFAULT_MAX_RETRIES: Int = 5

    /**
     * True when this breach has already been escalated and must not be escalated again. One
     * breach can be noticed twice, so dedupe on its token rather than on a pending job.
     *
     * A [token] of zero means "no breach is open", which can never have been handled.
     */
    fun isAlreadyHandled(token: Long, handledToken: Long): Boolean =
        token != 0L && token == handledToken

    /**
     * What to do once every channel has reported.
     *
     * [EscalationOutcome.Unconfirmed] counts as done: the send will likely complete on its own,
     * and retrying would alert the same person twice. Only [EscalationOutcome.Failed] is retried.
     *
     * [runAttemptCount] is zero on the first run, matching Android's `ListenableWorker`.
     */
    fun verdictFor(
        attempts: List<EscalationAttempt>,
        runAttemptCount: Int,
        maxRetries: Int = DEFAULT_MAX_RETRIES,
    ): EscalationVerdict = when {
        attempts.any {
            it.outcome is EscalationOutcome.Delivered || it.outcome is EscalationOutcome.Unconfirmed
        } -> EscalationVerdict.DONE

        // Unfinished setup, not a failure: retrying would only drain the battery. Also true for
        // an empty list.
        attempts.all { it.outcome is EscalationOutcome.NotConfigured } -> EscalationVerdict.DONE

        runAttemptCount < maxRetries -> EscalationVerdict.RETRY

        else -> EscalationVerdict.GIVE_UP
    }
}
