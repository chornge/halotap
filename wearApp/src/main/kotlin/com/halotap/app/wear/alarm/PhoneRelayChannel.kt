package com.halotap.app.wear.alarm

import com.halotap.app.escalation.BreachContext
import com.halotap.app.escalation.EscalationChannel
import com.halotap.app.escalation.EscalationOutcome
import com.halotap.app.escalation.PhoneRelay
import com.halotap.app.escalation.RelayedBreach
import io.github.chornge.kmpeer.PeerLink

/**
 * Hands the breach to the phone to text, for a watch that cannot text itself. Unconfirmed at
 * best: the Data Layer taking it says nothing about the phone, or its radio, having sent it.
 */
class PhoneRelayChannel(
    private val link: PeerLink,
    /** The breach's token, so the phone texts a breach once however often it is handed over. */
    private val token: Long,
) : EscalationChannel {

    override val id: String = ID

    override suspend fun escalate(context: BreachContext): EscalationOutcome {
        if (context.contacts.isEmpty()) return EscalationOutcome.NotConfigured

        val breach = RelayedBreach(
            token = token.takeIf { it != 0L } ?: context.occurredAtMillis,
            occurredAtMillis = context.occurredAtMillis,
            message = context.message,
        )
        // A failure throws, which the Escalator records as Failed and the worker retries.
        link.publish(PhoneRelay.BREACH_PATH, PhoneRelay.encodeBreach(breach))
        return EscalationOutcome.Unconfirmed("handed to the phone to text")
    }

    companion object {
        const val ID = "phone"
    }
}
