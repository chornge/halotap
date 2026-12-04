package com.halotap.app.wear.alarm

import android.content.Context
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.halotap.app.BreachReason
import com.halotap.app.escalation.AndroidHttpPoster
import com.halotap.app.escalation.BreachContext
import com.halotap.app.escalation.BreachMessages
import com.halotap.app.escalation.EscalationOutcome
import com.halotap.app.escalation.EscalationProgressStore
import com.halotap.app.escalation.EscalationVerdict
import com.halotap.app.escalation.EscalationVerdicts
import com.halotap.app.escalation.Escalator
import com.halotap.app.escalation.HttpEscalationChannel
import com.halotap.app.escalation.SmsEscalationChannel
import com.halotap.app.settings.AlertRecord
import com.halotap.app.settings.AndroidArmedMarkerStore
import com.halotap.app.settings.ArmedMarkerStore
import com.halotap.app.settings.KeystoreSettingsStore
import com.halotap.app.settings.SettingsStore
import io.github.chornge.kmpeer.DataLayerLink
import java.util.concurrent.TimeUnit

/** The only path that escalates, whether the breach came from the running app or an alarm. */
class EscalationWorker internal constructor(
    context: Context,
    parameters: WorkerParameters,
    private val settings: SettingsStore,
    private val progressStore: EscalationProgressStore,
    private val tokens: BreachTokens,
    private val markers: ArmedMarkerStore,
) : CoroutineWorker(context, parameters) {

    /**
     * WorkManager reflects for exactly this signature, so it must stay a separate constructor,
     * not default arguments. The injectable stores keep tests off the user's real PIN and contacts.
     */
    constructor(context: Context, parameters: WorkerParameters) : this(
        context = context,
        parameters = parameters,
        store = KeystoreSettingsStore(context.applicationContext),
    )

    private constructor(context: Context, parameters: WorkerParameters, store: KeystoreSettingsStore) : this(
        context = context,
        parameters = parameters,
        settings = store,
        progressStore = store,
        tokens = BreachTokens(context.applicationContext),
        markers = AndroidArmedMarkerStore(context.applicationContext),
    )

    override suspend fun doWork(): Result {
        val reason = inputData.getString(KEY_REASON)
            ?.let { name -> BreachReason.entries.firstOrNull { it.name == name } }
            ?: BreachReason.DEADLINE_PASSED

        // KEEP deduplicates against pending work only, so a breach already handled by a
        // completed run is caught here by its token.
        val token = inputData.getLong(KEY_TOKEN, 0L)
        if (EscalationVerdicts.isAlreadyHandled(token, tokens.handledToken())) {
            Log.i(TAG, "escalation skipped: breach $token was already handled")
            return Result.success()
        }

        val configured = settings.load()
        // Wall clock, not elapsed realtime: this one is reported rather than compared.
        val occurredAtMillis = System.currentTimeMillis()

        // The hold is over however this ends; the marker must not re-arm the app on next launch.
        markers.save(sinceMillis = null)

        val texting = if (WatchRadio.canText(applicationContext)) {
            SmsEscalationChannel(applicationContext)
        } else {
            PhoneRelayChannel(
                link = DataLayerLink(applicationContext),
                token = token,
                handoffs = PhoneHandoffs(applicationContext),
            )
        }
        val escalator = Escalator(
            listOf(
                texting,
                HttpEscalationChannel(poster = AndroidHttpPoster(), config = configured.http),
            ),
        )

        val attempts = escalator.escalate(
            BreachContext(
                reason = reason,
                occurredAtMillis = occurredAtMillis,
                contacts = configured.contacts,
                message = BreachMessages.forBreach(reason, configured.alertMessage),
                settingsUnreadable = configured.unreadable,
            ),
            progressStore.loadProgress(token),
        )

        val verdict = EscalationVerdicts.verdictFor(attempts, runAttemptCount)

        // Not marked before a retry, or the retry would skip itself on the check above.
        if (verdict == EscalationVerdict.RETRY) {
            progressStore.saveProgress(token, progressStore.loadProgress(token).after(attempts))
        } else {
            if (token != 0L) tokens.markHandled(token)
            progressStore.clearProgress()
        }

        val summary = attempts.joinToString(", ") { "${it.channelId}=${it.outcome.label()}" }

        // Written whatever the outcome, including "nothing configured", so the user can always
        // see that an alert was raised; standing down must not erase it.
        settings.saveLastAlert(
            AlertRecord(occurredAtMillis = occurredAtMillis, reason = reason, detail = summary),
        )

        // Channel ids and outcomes only: never log phone numbers, names or the message body.
        Log.i(TAG, "escalation finished: reason=$reason, $summary")
        val output = workDataOf(
            KEY_SUMMARY to summary,
            KEY_SUCCEEDED to escalator.succeeded(attempts),
            KEY_TOKEN to token,
        )

        return when (verdict) {
            EscalationVerdict.DONE -> Result.success(output)
            EscalationVerdict.RETRY -> Result.retry()
            EscalationVerdict.GIVE_UP -> Result.failure(output)
        }
    }

    private fun EscalationOutcome.label(): String = when (this) {
        is EscalationOutcome.Sent -> "sent"
        is EscalationOutcome.Unconfirmed -> "unconfirmed"
        is EscalationOutcome.NotConfigured -> "not-configured"
        is EscalationOutcome.Failed -> "failed"
        is EscalationOutcome.Partial -> "partial"
    }

    companion object {
        const val TAG = "HalotapEscalation"
        /** On every breach's work, so all of them can be watched together. */
        const val WORK_TAG = "halotap-escalation"
        const val KEY_REASON = "reason"
        const val KEY_TOKEN = "token"
        const val KEY_SUMMARY = "summary"
        const val KEY_SUCCEEDED = "succeeded"

        /**
         * One unique name per breach, with KEEP rather than REPLACE: the running app and a fired
         * alarm may both enqueue the same breach, and the second must be dropped rather than
         * texting contacts twice. A different breach must never be dropped, even while an
         * earlier one's send is still retrying.
         */
        fun enqueue(context: Context, reason: BreachReason, token: Long) {
            val request = OneTimeWorkRequestBuilder<EscalationWorker>()
                .setInputData(
                    Data.Builder()
                        .putString(KEY_REASON, reason.name)
                        .putLong(KEY_TOKEN, token)
                        .build(),
                )
                .addTag(WORK_TAG)
                .setBackoffCriteria(
                    BackoffPolicy.EXPONENTIAL,
                    EscalationVerdicts.FIRST_RETRY_DELAY_MILLIS,
                    TimeUnit.MILLISECONDS,
                )
                .build()

            WorkManager.getInstance(context)
                .enqueueUniqueWork(uniqueName(token), ExistingWorkPolicy.KEEP, request)
        }

        fun cancel(context: Context, token: Long) {
            WorkManager.getInstance(context).cancelUniqueWork(uniqueName(token))
        }

        private fun uniqueName(token: Long) = "$WORK_TAG-$token"
    }
}
