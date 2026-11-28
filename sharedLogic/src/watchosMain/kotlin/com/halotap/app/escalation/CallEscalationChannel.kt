package com.halotap.app.escalation

import platform.CallKit.CXCall
import platform.CallKit.CXCallObserver
import platform.Foundation.NSURL
import platform.WatchKit.WKApplication

/**
 * The Apple Watch default: call the first contact. watchOS cannot send a text without the user
 * tapping Send, so dialling is the only alarm it raises without a server.
 *
 * Only one call can be live, so reaching everyone else is the [HttpEscalationChannel]'s job.
 */
class CallEscalationChannel(
    private val callObserver: CXCallObserver = CXCallObserver(),
    override val id: String = ID,
) : EscalationChannel {

    override suspend fun escalate(context: BreachContext): EscalationOutcome {
        val contact = context.contacts.firstOrNull() ?: return EscalationOutcome.NotConfigured

        // Dialling now would do nothing or interrupt the live call, so report it as failed.
        if (hasLiveCall()) {
            return EscalationOutcome.Failed(
                "a call is already in progress, so ${contact.name} could not be dialled",
            )
        }

        val digits = contact.phoneNumber.filter { it.isDigit() || it == '+' }
        val url = NSURL.URLWithString("tel://$digits")
            ?: return EscalationOutcome.Failed("${contact.name}: unusable phone number")

        @Suppress("TooGenericExceptionCaught") // Dialling must not crash the breach path.
        return try {
            WKApplication.sharedApplication().openSystemURL(url)
            // Unconfirmed, not Delivered: openSystemURL reports neither success nor failure.
            EscalationOutcome.Unconfirmed("dialling ${contact.name}")
        } catch (failure: Throwable) {
            EscalationOutcome.Failed(failure.message ?: "could not place the call")
        }
    }

    private fun hasLiveCall(): Boolean =
        callObserver.calls.any { call -> (call as? CXCall)?.hasEnded == false }

    companion object {
        const val ID: String = "call"
    }
}
