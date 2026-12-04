package com.halotap.app.sync

import android.content.Context
import android.util.Log
import com.halotap.app.escalation.EmergencyContact
import com.halotap.app.escalation.EscalationOutcome
import com.halotap.app.escalation.PhoneRelay
import com.halotap.app.escalation.RelayOutcome
import com.halotap.app.escalation.RelayRecall
import com.halotap.app.escalation.RelayResult
import com.halotap.app.escalation.SmsEscalationChannel
import com.halotap.app.escalation.outcomeGiven
import com.halotap.app.settings.KeystoreSettingsStore
import io.github.chornge.kmpeer.DataLayerLink
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import java.text.DateFormat
import java.util.Date
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration.Companion.seconds

class BreachRelay(
    private val context: Context,
    private val sendTexts: suspend (List<EmergencyContact>, String) -> EscalationOutcome =
        { contacts, message -> SmsEscalationChannel(context).text(contacts, message) },
    private val publishResult: suspend (Map<String, Any?>) -> Unit = { result ->
        DataLayerLink(context).publish(PhoneRelay.RESULT_PATH, result)
    },
    private val preferencesName: String = PREFERENCES,
) {

    private val relayed = context.getSharedPreferences(preferencesName, Context.MODE_PRIVATE)

    fun text(payload: Map<String, Any?>) {
        val recall = PhoneRelay.decodeRecall(payload)
        if (recall != null) {
            withdraw(recall)
            return
        }
        val breach = PhoneRelay.decodeBreach(payload)
        if (breach == null) {
            Log.w(TAG, "breach relay refused: unreadable payload")
            return
        }
        if (reportedAgain(breach.token, breach.occurredAtMillis)) return

        val settings = KeystoreSettingsStore(context).load()
        val contacts = settings.contacts
        val text = PhoneRelay.textToSend(breach, nowMillis = System.currentTimeMillis()) { millis ->
            DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(millis))
        }
        val sent = await { sendTexts(contacts, text) }
            ?.getOrElse { EscalationOutcome.Failed(it.message ?: "send threw") }
            ?: EscalationOutcome.Unconfirmed("still sending")
        val outcome = outcomeGiven(sent, settingsUnreadable = settings.unreadable)
        val result = RelayResult(breach.token, breach.occurredAtMillis, RelayOutcome.of(outcome))

        // After the attempt: texting twice on a redelivery beats never texting.
        remember(result)

        // Counts and outcomes only: never log names, numbers or the message.
        Log.i(TAG, "breach relayed: ${outcome.label()} to ${contacts.size} contact(s)")
        report(result)
    }

    private fun withdraw(recall: RelayRecall) {
        if (reportedAgain(recall.token, recall.occurredAtMillis)) return
        val result = RelayResult(recall.token, recall.occurredAtMillis, RelayOutcome.RECALLED)
        remember(result)
        Log.i(TAG, "breach relay recalled before texting")
        report(result)
    }

    private fun reportedAgain(token: Long, occurredAtMillis: Long): Boolean {
        if (relayed.getLong(KEY_LAST_TOKEN, 0L) != token) return false
        val earlier = relayed.getString(KEY_LAST_OUTCOME, null)
            ?.let { name -> RelayOutcome.entries.firstOrNull { it.name == name } }
        if (earlier == null) {
            Log.i(TAG, "breach relay skipped: already texted")
        } else {
            Log.i(TAG, "breach relay already handled: reporting its result again")
            report(RelayResult(token, occurredAtMillis, earlier))
        }
        return true
    }

    private fun remember(result: RelayResult) {
        relayed.edit()
            .putLong(KEY_LAST_TOKEN, result.token)
            .putString(KEY_LAST_OUTCOME, result.outcome.name)
            .commit()
    }

    private fun report(result: RelayResult) {
        val reported = await { publishResult(PhoneRelay.encodeResult(result)) }
        when {
            reported == null -> Log.w(TAG, "breach result not sent: timed out")
            reported.isFailure -> Log.w(TAG, "breach result not sent", reported.exceptionOrNull())
            else -> Log.i(TAG, "breach result sent: ${result.outcome.name.lowercase()}")
        }
    }

    // Blocks kmpeer's listener thread: returning early would let the process go mid-send.
    private fun <T> await(work: suspend () -> T): Result<T>? = runBlocking {
        withTimeoutOrNull(SEND_WAIT) {
            runCatching { work() }.onFailure { if (it is CancellationException) throw it }
        }
    }

    private fun EscalationOutcome.label(): String = when (this) {
        is EscalationOutcome.Sent -> "sent"
        is EscalationOutcome.Unconfirmed -> "unconfirmed"
        is EscalationOutcome.NotConfigured -> "no contacts"
        is EscalationOutcome.Failed -> "failed"
        is EscalationOutcome.Partial -> "partial"
    }

    private companion object {
        const val TAG = "HalotapRelay"
        const val PREFERENCES = "halotap.relay"
        const val KEY_LAST_TOKEN = "lastToken"
        const val KEY_LAST_OUTCOME = "lastOutcome"

        // Past the SMS channel's own 30 s wait, so that wait always decides.
        val SEND_WAIT = 45.seconds
    }
}
