package com.halotap.app.escalation

/**
 * What earlier runs of one breach's escalation did, so a retry alerts only whoever was missed.
 * Immutable: [after] returns a copy with a run's attempts folded in.
 */
class EscalationProgress private constructor(
    private val done: Map<String, EscalationOutcome>,
    private val reachedBy: Map<String, Set<String>>,
) {
    constructor() : this(emptyMap(), emptyMap())

    /** How [channelId] finished in an earlier run, or null while it still has work to do. */
    fun finished(channelId: String): EscalationOutcome? = done[channelId]

    /** The phone numbers [channelId] has already reached. */
    fun reached(channelId: String): Set<String> = reachedBy[channelId].orEmpty()

    fun after(attempts: List<EscalationAttempt>): EscalationProgress {
        val done = done.toMutableMap()
        val reachedBy = reachedBy.toMutableMap()
        for ((channelId, outcome) in attempts) {
            when (outcome) {
                is EscalationOutcome.Failed -> Unit
                is EscalationOutcome.Partial -> reachedBy[channelId] = reached(channelId) + outcome.reached
                else -> done[channelId] = outcome
            }
        }
        return EscalationProgress(done, reachedBy)
    }

    /**
     * One entry per line. A value that breaks the format decodes as nothing reached, so the
     * failure mode is sending again, never skipping someone.
     */
    fun encode(): String = buildList {
        done.forEach { (channelId, outcome) ->
            when (outcome) {
                is EscalationOutcome.Sent -> add("$DONE\t$channelId\t$SENT")
                is EscalationOutcome.NotConfigured -> add("$DONE\t$channelId\t$NOT_CONFIGURED")
                is EscalationOutcome.Unconfirmed -> add("$DONE\t$channelId\t$UNCONFIRMED\t${outcome.detail}")
                is EscalationOutcome.Failed, is EscalationOutcome.Partial -> Unit
            }
        }
        reachedBy.forEach { (channelId, numbers) ->
            numbers.forEach { add("$REACHED\t$channelId\t$it") }
        }
    }.joinToString("\n")

    override fun equals(other: Any?): Boolean =
        other is EscalationProgress && other.done == done && other.reachedBy == reachedBy

    override fun hashCode(): Int = 31 * done.hashCode() + reachedBy.hashCode()

    companion object {
        private const val DONE = "done"
        private const val REACHED = "reached"
        private const val SENT = "sent"

        /** What progress saved before [EscalationOutcome.Sent] had that name calls it. */
        private const val SENT_FORMERLY = "delivered"
        private const val NOT_CONFIGURED = "not-configured"
        private const val UNCONFIRMED = "unconfirmed"

        fun decode(raw: String?): EscalationProgress {
            val done = mutableMapOf<String, EscalationOutcome>()
            val reachedBy = mutableMapOf<String, Set<String>>()
            raw.orEmpty().lineSequence().forEach { line ->
                val kind = line.substringBefore('\t')
                val channelId = line.afterTab().substringBefore('\t')
                val value = line.afterTab().afterTab()
                if (channelId.isEmpty() || value.isEmpty()) return@forEach
                when (kind) {
                    REACHED -> reachedBy[channelId] = reachedBy[channelId].orEmpty() + value
                    DONE -> outcomeFor(value)?.let { done[channelId] = it }
                }
            }
            return EscalationProgress(done, reachedBy)
        }

        private fun outcomeFor(value: String): EscalationOutcome? = when (value.substringBefore('\t')) {
            SENT, SENT_FORMERLY -> EscalationOutcome.Sent
            NOT_CONFIGURED -> EscalationOutcome.NotConfigured
            UNCONFIRMED -> EscalationOutcome.Unconfirmed(value.afterTab())
            else -> null
        }

        private fun String.afterTab(): String = substringAfter('\t', missingDelimiterValue = "")
    }
}

/**
 * Keeps an [EscalationProgress] between retries. It names the contacts reached, so store it as
 * securely as they are.
 */
interface EscalationProgressStore {

    /** The progress saved for [token], or a fresh one if what is saved belongs to another breach. */
    fun loadProgress(token: Long): EscalationProgress

    fun saveProgress(token: Long, progress: EscalationProgress)

    fun clearProgress()
}

/** For tests; nothing survives a restart. */
class InMemoryEscalationProgressStore : EscalationProgressStore {

    private var saved: Pair<Long, EscalationProgress>? = null

    override fun loadProgress(token: Long): EscalationProgress =
        saved?.takeIf { it.first == token }?.second ?: EscalationProgress()

    override fun saveProgress(token: Long, progress: EscalationProgress) {
        saved = token to progress
    }

    override fun clearProgress() {
        saved = null
    }
}
