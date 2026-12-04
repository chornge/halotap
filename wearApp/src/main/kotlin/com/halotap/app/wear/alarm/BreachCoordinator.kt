package com.halotap.app.wear.alarm

import android.content.Context
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.halotap.app.BreachReason
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map

/** The UI's only route to escalation; the sending happens in a worker that outlives the screen. */
class BreachCoordinator(private val context: Context) : Breaches {

    private val alarms = BreachAlarms(context)

    private val tokens = BreachTokens(context)

    private val relayResults = RelayResults(context)

    private val handoffs = PhoneHandoffs(context, relayResults)

    /**
     * Deliberately does not cancel escalation work: a previous breach's failed send may still
     * be retrying, and [summaries] already ignores finished runs from other breaches.
     */
    override fun challengeOpened(deadlineElapsedRealtime: Long) {
        tokens.open(deadlineElapsedRealtime)
        alarms.schedule(deadlineElapsedRealtime, BreachReason.DEADLINE_PASSED)
    }

    override fun holdLeased(untilElapsedRealtime: Long) = challengeOpened(untilElapsedRealtime)

    override fun openDeadline(): Long = tokens.openToken()

    override fun handledDeadline(): Long = tokens.handledToken()

    /**
     * Cancels only this challenge's escalation, which exists only if its alarm raced an in-time
     * disarm, and recalls it from the phone if it was handed over. An earlier breach may still be
     * sending, and a later disarm must not recall it.
     */
    override fun standDown() {
        alarms.cancel()
        val token = tokens.openToken()
        if (handoffs.markRecalled(token)) RecallWorker.enqueue(context, token)
        EscalationWorker.cancel(context, token)
        // Must clear, or the next boot would announce a power loss after an ordinary disarm.
        tokens.clearOpen()
    }

    /**
     * Clears only the token. The worker is left running: it may still be waiting on the radio
     * to confirm a text.
     */
    override fun alertCleared() {
        tokens.clearOpen()
    }

    /** Uses the same worker and unique work name as the alarm path, so the two cannot both send. */
    override fun breachNow(reason: BreachReason) {
        alarms.cancel()
        EscalationWorker.enqueue(context, reason, tokens.openToken())
    }

    fun canScheduleExact(): Boolean = alarms.canScheduleExact()

    /**
     * Matched on the token, not on whatever finished last: every breach's work shares the tag and
     * finished runs linger, so a previous breach's result must never be shown as this one's.
     */
    override fun summaries(): Flow<String?> =
        combine(workSummaries(), relayResults.changes()) { summary, relayed ->
            if (summary == null || relayed == null || relayed.token != tokens.openToken()) {
                summary
            } else {
                PhoneRelayChannel.settle(summary, relayed.outcome)
            }
        }

    private fun workSummaries(): Flow<String?> =
        WorkManager.getInstance(context)
            .getWorkInfosByTagFlow(EscalationWorker.WORK_TAG)
            .map { infos ->
                val open = tokens.openToken()
                infos.firstNotNullOfOrNull { info ->
                    when {
                        info.state != WorkInfo.State.SUCCEEDED &&
                            info.state != WorkInfo.State.FAILED -> null

                        info.outputData.getLong(EscalationWorker.KEY_TOKEN, 0L) != open -> null

                        else -> info.outputData.getString(EscalationWorker.KEY_SUMMARY)
                    }
                }
            }
}
