package com.halotap.app.wear.alarm

import android.content.Context
import android.content.SharedPreferences
import com.halotap.app.escalation.RelayOutcome
import com.halotap.app.escalation.RelayResult
import com.halotap.app.settings.AlertRecord
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/** The phone's report on the last breach it texted for this watch. */
class RelayResults(
    context: Context,
    preferencesName: String = PREFERENCES,
) {

    private val preferences =
        context.applicationContext.getSharedPreferences(preferencesName, Context.MODE_PRIVATE)

    fun save(result: RelayResult) {
        preferences.edit()
            .putLong(KEY_TOKEN, result.token)
            .putLong(KEY_OCCURRED_AT, result.occurredAtMillis)
            .putString(KEY_OUTCOME, result.outcome.name)
            .apply()
    }

    fun latest(): RelayResult? {
        val name = preferences.getString(KEY_OUTCOME, null) ?: return null
        val outcome = RelayOutcome.entries.firstOrNull { it.name == name } ?: return null
        return RelayResult(
            token = preferences.getLong(KEY_TOKEN, 0L),
            occurredAtMillis = preferences.getLong(KEY_OCCURRED_AT, 0L),
            outcome = outcome,
        )
    }

    fun changes(): Flow<RelayResult?> = callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> trySend(latest()) }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        send(latest())
        awaitClose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    fun settle(record: AlertRecord): AlertRecord {
        val result = latest()?.takeIf { it.occurredAtMillis == record.occurredAtMillis } ?: return record
        return record.copy(detail = PhoneRelayChannel.settle(record.detail, result.outcome))
    }

    private companion object {
        const val PREFERENCES = "halotap.relay-result"
        const val KEY_TOKEN = "token"
        const val KEY_OCCURRED_AT = "occurredAt"
        const val KEY_OUTCOME = "outcome"
    }
}
