package com.halotap.app.wear.alarm

import com.halotap.app.escalation.BreachContext
import com.halotap.app.escalation.EscalationChannel
import com.halotap.app.escalation.EscalationOutcome
import com.halotap.app.escalation.PhoneRelay
import com.halotap.app.escalation.RelayOutcome
import com.halotap.app.escalation.RelayedBreach
import io.github.chornge.kmpeer.PeerLink

class PhoneRelayChannel(
    private val link: PeerLink,
    private val token: Long,
    private val handoffs: PhoneHandoffs,
) : EscalationChannel {

    override val id: String = ID

    override suspend fun escalate(context: BreachContext): EscalationOutcome {
        if (context.contacts.isEmpty()) return EscalationOutcome.NotConfigured

        val breach = RelayedBreach(
            token = token.takeIf { it != 0L } ?: context.occurredAtMillis,
            occurredAtMillis = context.occurredAtMillis,
            message = context.message,
        )
        handoffs.handOver(breach) { payload -> link.publish(PhoneRelay.BREACH_PATH, payload) }
        // Never Sent: the Data Layer taking it says nothing about the phone having texted.
        return EscalationOutcome.Unconfirmed("handed to the phone to text")
    }

    companion object {
        const val ID = "phone"

        /** [summary] once the phone has reported what it did with the breach. */
        fun settle(summary: String, outcome: RelayOutcome): String {
            val label = when (outcome) {
                RelayOutcome.TEXTED -> "sent"
                RelayOutcome.UNCONFIRMED -> "sent-unconfirmed"
                RelayOutcome.FAILED -> "failed"
                RelayOutcome.NO_CONTACTS -> "not-configured"
                RelayOutcome.PARTIAL -> "partial"
                RelayOutcome.RECALLED -> "recalled"
            }
            return summary.replace("$ID=unconfirmed", "$ID=$label")
        }
    }
}
