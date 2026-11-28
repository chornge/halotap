package com.halotap.app.sync

import android.content.Context
import android.util.Log
import com.halotap.app.escalation.EscalationOutcome
import com.halotap.app.escalation.PhoneRelay
import com.halotap.app.escalation.SmsEscalationChannel
import com.halotap.app.settings.KeystoreSettingsStore
import io.github.chornge.kmpeer.PeerListenerService
import java.text.DateFormat
import java.util.Date
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.startCoroutine

/**
 * Texts the contacts when a watch that cannot text hands its breach over. A service, so it works
 * with the phone app closed; it holds its background thread until the radio has answered, so the
 * process is not let go mid-send.
 */
class BreachRelayService : PeerListenerService() {

    override fun onReceive(path: String, payload: Map<String, Any?>) {
        if (path != PhoneRelay.BREACH_PATH) return

        val breach = PhoneRelay.decodeBreach(payload)
        if (breach == null) {
            Log.w(TAG, "breach relay refused: unreadable payload")
            return
        }

        val relayed = getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
        if (relayed.getLong(KEY_LAST_TOKEN, 0L) == breach.token) {
            Log.i(TAG, "breach relay skipped: already texted")
            return
        }

        val contacts = KeystoreSettingsStore(applicationContext).load().contacts
        val text = PhoneRelay.textToSend(breach, nowMillis = System.currentTimeMillis()) { millis ->
            DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(millis))
        }
        val outcome = awaitSend { SmsEscalationChannel(applicationContext).text(contacts, text) }

        // Marked after the attempt, whatever it was: if the process dies mid-send, texting twice
        // on a redelivery beats never texting.
        relayed.edit().putLong(KEY_LAST_TOKEN, breach.token).apply()

        // Counts and outcomes only: never log the numbers or the message.
        Log.i(TAG, "breach relayed: ${outcome.label()} to ${contacts.size} contact(s)")
    }

    private fun awaitSend(send: suspend () -> EscalationOutcome): EscalationOutcome {
        val done = CountDownLatch(1)
        var outcome: EscalationOutcome = EscalationOutcome.Unconfirmed("still sending")
        send.startCoroutine(
            Continuation(EmptyCoroutineContext) { result ->
                outcome = result.getOrElse { EscalationOutcome.Failed(it.message ?: "send threw") }
                done.countDown()
            },
        )
        done.await(SEND_WAIT_SECONDS, TimeUnit.SECONDS)
        return outcome
    }

    private fun EscalationOutcome.label(): String = when (this) {
        is EscalationOutcome.Delivered -> "delivered"
        is EscalationOutcome.Unconfirmed -> "unconfirmed"
        is EscalationOutcome.NotConfigured -> "no contacts"
        is EscalationOutcome.Failed -> "failed ($reason)"
    }

    private companion object {
        const val TAG = "HalotapRelay"
        const val PREFERENCES = "halotap.relay"
        const val KEY_LAST_TOKEN = "lastToken"

        /** Past the SMS channel's own 30 s wait for the radio, so that wait always decides. */
        const val SEND_WAIT_SECONDS = 45L
    }
}
