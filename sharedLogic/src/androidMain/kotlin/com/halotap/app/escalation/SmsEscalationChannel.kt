package com.halotap.app.escalation

import android.Manifest
import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.telephony.SmsManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

/**
 * The Android and Wear OS default: text every emergency contact, with no tap required.
 *
 * Needs [Manifest.permission.SEND_SMS]; an ACTION_SENDTO intent would make the user tap send.
 *
 * Waits for each `sentIntent` result: `sendTextMessage` returns normally with no signal, SIM or
 * service, so not throwing does not mean the text was sent.
 */
class SmsEscalationChannel(
    private val appContext: Context,
    private val resultTimeoutMillis: Long = DEFAULT_RESULT_TIMEOUT_MILLIS,
    override val id: String = ID,
) : EscalationChannel {

    override suspend fun escalate(context: BreachContext): EscalationOutcome =
        text(context.contacts, context.message)

    /** Canceling it stops the texts not yet handed to the radio; those already handed over still go. */
    suspend fun text(contacts: List<EmergencyContact>, message: String): EscalationOutcome =
        suspendCancellableCoroutine { continuation ->
            val outgoing = Outgoing(contacts, message)
            continuation.invokeOnCancellation { outgoing.canceled = true }
            // Off the caller's thread: this blocks waiting on the radio.
            Dispatchers.IO.asExecutor().execute { continuation.resume(send(outgoing)) }
        }

    private class Outgoing(val contacts: List<EmergencyContact>, val message: String) {
        @Volatile
        var canceled = false
    }

    private fun send(breach: Outgoing): EscalationOutcome {
        if (breach.contacts.isEmpty()) return EscalationOutcome.NotConfigured
        if (!hasPermission()) return EscalationOutcome.Failed("SEND_SMS not granted")

        val manager = smsManager() ?: return EscalationOutcome.Failed("no SmsManager available")

        val action = "$ACTION_SENT.${System.nanoTime()}"
        val results = ConcurrentHashMap<Int, Int>()
        val parts = breach.contacts.map { manager.divideMessage(breach.message) }
        val expected = parts.sumOf { it.size }
        val latch = CountDownLatch(expected)

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                results[intent.getIntExtra(EXTRA_TICKET, -1)] = resultCode
                latch.countDown()
            }
        }
        registerReceiver(receiver, action)

        val failures = mutableListOf<String>()
        var ticket = 0
        val ticketsByContact = breach.contacts.indices.associateWith { mutableListOf<Int>() }

        try {
            breach.contacts.forEachIndexed { index, contact ->
                if (breach.canceled) return EscalationOutcome.Failed("canceled")
                val messageParts = parts[index]
                val intents = ArrayList<PendingIntent>(messageParts.size)
                repeat(messageParts.size) {
                    ticketsByContact.getValue(index) += ticket
                    intents += sentIntent(action, ticket)
                    ticket++
                }

                try {
                    if (messageParts.size > 1) {
                        manager.sendMultipartTextMessage(
                            contact.phoneNumber, null, messageParts, intents, null,
                        )
                    } else {
                        manager.sendTextMessage(
                            contact.phoneNumber, null, breach.message, intents.first(), null,
                        )
                    }
                } catch (failure: IllegalArgumentException) {
                    // Only a malformed number throws synchronously; its tickets will never arrive.
                    failures += "${contact.name}: ${failure.message ?: "unusable number"}"
                    repeat(messageParts.size) { latch.countDown() }
                }
            }

            val settled = latch.await(resultTimeoutMillis, TimeUnit.MILLISECONDS)
            return verdict(breach, ticketsByContact, results, failures, settled)
        } finally {
            runCatching { appContext.unregisterReceiver(receiver) }
        }
    }

    /**
     * A contact is reached only when every part of their message reported [Activity.RESULT_OK].
     * One still outstanding is not sent to again: the radio may yet send it. Some contacts
     * failing while others did not is [EscalationOutcome.Partial], so the failed ones are retried.
     */
    private fun verdict(
        breach: Outgoing,
        ticketsByContact: Map<Int, List<Int>>,
        results: Map<Int, Int>,
        failures: MutableList<String>,
        settled: Boolean,
    ): EscalationOutcome {
        val sent = mutableSetOf<String>()
        val pending = mutableSetOf<String>()

        ticketsByContact.forEach { (index, tickets) ->
            val contact = breach.contacts[index]
            val codes = tickets.map { results[it] }
            when {
                codes.any { it == null } -> pending += contact.phoneNumber
                codes.all { it == Activity.RESULT_OK } -> sent += contact.phoneNumber
                else -> {
                    val error = codes.filterNotNull().first { it != Activity.RESULT_OK }
                    failures += "${contact.name}: ${error.describe()}"
                }
            }
        }

        val reached = sent + pending
        return when {
            failures.isNotEmpty() && reached.isNotEmpty() ->
                EscalationOutcome.Partial(reached, failures.joinToString("; "))
            sent.isNotEmpty() -> EscalationOutcome.Sent
            pending.isNotEmpty() || !settled -> EscalationOutcome.Unconfirmed(
                "handed to the radio; no confirmation within ${resultTimeoutMillis}ms",
            )
            else -> EscalationOutcome.Failed(failures.joinToString("; ").ifEmpty { "send failed" })
        }
    }

    private fun Int.describe(): String = when (this) {
        SmsManager.RESULT_ERROR_NO_SERVICE -> "no service"
        SmsManager.RESULT_ERROR_RADIO_OFF -> "radio off"
        SmsManager.RESULT_ERROR_NULL_PDU -> "null PDU"
        SmsManager.RESULT_ERROR_GENERIC_FAILURE -> "generic failure"
        else -> "error $this"
    }

    private fun registerReceiver(receiver: BroadcastReceiver, action: String) {
        val filter = IntentFilter(action)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            // Required from API 33. Not exported: only this app's own PendingIntents fire it.
            appContext.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            appContext.registerReceiver(receiver, filter)
        }
    }

    // Mutable because some telephony stacks fill in the failure detail; explicit to this package,
    // so nothing else can reach it.
    private fun sentIntent(action: String, ticket: Int): PendingIntent =
        PendingIntent.getBroadcast(
            appContext,
            ticket,
            Intent(action).setPackage(appContext.packageName).putExtra(EXTRA_TICKET, ticket),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
        )

    private fun hasPermission(): Boolean =
        appContext.checkSelfPermission(Manifest.permission.SEND_SMS) ==
            PackageManager.PERMISSION_GRANTED

    private fun smsManager(): SmsManager? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            appContext.getSystemService(SmsManager::class.java)
        } else {
            @Suppress("DEPRECATION")
            SmsManager.getDefault()
        }

    companion object {
        const val ID: String = "sms"

        /** How long to wait for the radio before reporting it unconfirmed. */
        const val DEFAULT_RESULT_TIMEOUT_MILLIS: Long = 30_000

        private const val ACTION_SENT = "com.halotap.app.SMS_SENT"
        private const val EXTRA_TICKET = "ticket"
    }
}
