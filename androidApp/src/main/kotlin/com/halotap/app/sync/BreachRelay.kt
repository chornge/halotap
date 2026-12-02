package com.halotap.app.sync

import android.content.Context
import android.util.Log
import com.halotap.app.escalation.EscalationOutcome
import com.halotap.app.escalation.PhoneRelay
import com.halotap.app.escalation.RelayOutcome
import com.halotap.app.escalation.RelayResult
import com.halotap.app.escalation.SmsEscalationChannel
import com.halotap.app.escalation.outcomeGiven
import com.halotap.app.settings.KeystoreSettingsStore
import io.github.chornge.kmpeer.DataLayerLink
import java.text.DateFormat
import java.util.Date
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.startCoroutine

class BreachRelay(private val context: Context) {

    fun text(payload: Map<String, Any?>) {
        val breach = PhoneRelay.decodeBreach(payload)
        if (breach == null) {
            Log.w(TAG, "breach relay refused: unreadable payload")
            return
        }

        val relayed = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
        if (relayed.getLong(KEY_LAST_TOKEN, 0L) == breach.token) {
            Log.i(TAG, "breach relay skipped: already texted")
            return
        }

        val settings = KeystoreSettingsStore(context).load()
        val contacts = settings.contacts
        val text = PhoneRelay.textToSend(breach, nowMillis = System.currentTimeMillis()) { millis ->
            DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(millis))
        }
        val sent = await { SmsEscalationChannel(context).text(contacts, text) }
            ?.getOrElse { EscalationOutcome.Failed(it.message ?: "send threw") }
            ?: EscalationOutcome.Unconfirmed("still sending")
        val outcome = outcomeGiven(sent, settingsUnreadable = settings.unreadable)

        // After the attempt: texting twice on a redelivery beats never texting.
        relayed.edit().putLong(KEY_LAST_TOKEN, breach.token).apply()

        // Counts and outcomes only: never log the numbers or the message.
        Log.i(TAG, "breach relayed: ${outcome.label()} to ${contacts.size} contact(s)")

        val result = RelayResult(breach.token, breach.occurredAtMillis, RelayOutcome.of(outcome))
        val reported = await {
            DataLayerLink(context).publish(PhoneRelay.RESULT_PATH, PhoneRelay.encodeResult(result))
        }
        when {
            reported == null -> Log.w(TAG, "breach result not sent: timed out")
            reported.isFailure -> Log.w(TAG, "breach result not sent", reported.exceptionOrNull())
            else -> Log.i(TAG, "breach result sent: ${outcome.label()}")
        }
    }

    // Blocks kmpeer's listener thread: returning early would let the process go mid-send.
    private fun <T> await(work: suspend () -> T): Result<T>? {
        val done = CountDownLatch(1)
        var outcome: Result<T>? = null
        work.startCoroutine(
            Continuation(EmptyCoroutineContext) { result ->
                outcome = result
                done.countDown()
            },
        )
        return if (done.await(SEND_WAIT_SECONDS, TimeUnit.SECONDS)) outcome else null
    }

    private fun EscalationOutcome.label(): String = when (this) {
        is EscalationOutcome.Delivered -> "delivered"
        is EscalationOutcome.Unconfirmed -> "unconfirmed"
        is EscalationOutcome.NotConfigured -> "no contacts"
        is EscalationOutcome.Failed -> "failed ($reason)"
        is EscalationOutcome.Partial -> "partial"
    }

    private companion object {
        const val TAG = "HalotapRelay"
        const val PREFERENCES = "halotap.relay"
        const val KEY_LAST_TOKEN = "lastToken"

        // Past the SMS channel's own 30 s wait, so that wait always decides.
        const val SEND_WAIT_SECONDS = 45L
    }
}
