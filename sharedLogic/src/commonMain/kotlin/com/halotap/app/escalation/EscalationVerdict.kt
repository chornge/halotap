package com.halotap.app.escalation

enum class EscalationVerdict {

    /**
     * Every channel finished, or there was nothing configured to send, or the retries are spent
     * after something got out.
     */
    DONE,

    /** A channel or a contact is still owed the alert. */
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

    /** The wait before the first retry; each later one doubles it. */
    const val FIRST_RETRY_DELAY_MILLIS: Long = 30_000

    /** How long to wait before retrying after run [runAttemptCount], which is zero for the first. */
    fun retryDelayMillis(runAttemptCount: Int): Long =
        FIRST_RETRY_DELAY_MILLIS shl runAttemptCount.coerceIn(0, MAX_DELAY_DOUBLINGS)

    private const val MAX_DELAY_DOUBLINGS = 8

    /**
     * What to do once every channel has reported.
     *
     * One channel getting through does not end the retries of another, nor one contact reached
     * those of the rest: a breach is when redundancy matters most. Retries send only to what is
     * still owed, given the run's [EscalationProgress].
     *
     * [EscalationOutcome.Unconfirmed] counts as finished: the send will likely complete on its
     * own, and retrying would alert the same person twice. Nothing configured is not a failure,
     * unless the settings could not be read, in which case the channel reports it as failed.
     *
     * [runAttemptCount] is zero on the first run, matching Android's `ListenableWorker`.
     */
    fun verdictFor(
        attempts: List<EscalationAttempt>,
        runAttemptCount: Int,
        maxRetries: Int = DEFAULT_MAX_RETRIES,
    ): EscalationVerdict = when {
        attempts.none { it.outcome.isOwed() } -> EscalationVerdict.DONE

        runAttemptCount < maxRetries -> EscalationVerdict.RETRY

        attempts.any {
            it.outcome is EscalationOutcome.Delivered ||
                it.outcome is EscalationOutcome.Unconfirmed ||
                it.outcome is EscalationOutcome.Partial
        } -> EscalationVerdict.DONE

        else -> EscalationVerdict.GIVE_UP
    }

    private fun EscalationOutcome.isOwed(): Boolean =
        this is EscalationOutcome.Failed || this is EscalationOutcome.Partial
}
