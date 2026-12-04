package com.halotap.app.wear.alarm

import android.content.Context
import com.halotap.app.escalation.PhoneRelay
import com.halotap.app.escalation.RelayRecall
import com.halotap.app.escalation.RelayedBreach
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.coroutines.cancellation.CancellationException

/**
 * The last breach handed to the phone, so that a disarm that raced its alarm can recall it.
 *
 * Every breach and recall goes out on one Data Layer path, and each write replaces the one before
 * it. A recall therefore waits for a handover still in flight, and is never sent while an earlier
 * breach is still waiting on the phone, since replacing that one would lose it.
 */
class PhoneHandoffs(
    context: Context,
    private val results: RelayResults = RelayResults(context),
    preferencesName: String = PREFERENCES,
) {

    private val preferences =
        context.applicationContext.getSharedPreferences(preferencesName, Context.MODE_PRIVATE)

    suspend fun handOver(breach: RelayedBreach, publish: suspend (Map<String, Any?>) -> Unit) {
        lock.withLock {
            val previous = preferences.getLong(KEY_TOKEN, 0L)
            val earlierWaiting = if (previous == breach.token) {
                preferences.getBoolean(KEY_EARLIER_WAITING, false)
            } else {
                previous != 0L && results.latest()?.token != previous
            }
            // Recorded before the recall check, as markRecalled writes before reading this.
            preferences.edit()
                .putLong(KEY_TOKEN, breach.token)
                .putLong(KEY_OCCURRED_AT, breach.occurredAtMillis)
                .putBoolean(KEY_EARLIER_WAITING, earlierWaiting)
                .commit()
            if (preferences.getLong(KEY_RECALLED, 0L) == breach.token) {
                throw CancellationException("a disarm recalled breach ${breach.token}")
            }
            // Finished even when canceled, so a recall waiting on the lock lands after it.
            withContext(NonCancellable) { publish(PhoneRelay.encodeBreach(breach)) }
        }
    }

    /** Returns whether the breach for [token] may have been handed over, and so needs a [recall]. */
    fun markRecalled(token: Long): Boolean {
        if (token == 0L) return false
        preferences.edit().putLong(KEY_RECALLED, token).commit()
        return preferences.getLong(KEY_TOKEN, 0L) == token
    }

    suspend fun recall(token: Long, publish: suspend (Map<String, Any?>) -> Unit): Boolean =
        lock.withLock {
            if (token == 0L || preferences.getLong(KEY_TOKEN, 0L) != token) return@withLock false
            if (preferences.getBoolean(KEY_EARLIER_WAITING, false)) return@withLock false
            publish(PhoneRelay.encodeRecall(RelayRecall(token, preferences.getLong(KEY_OCCURRED_AT, 0L))))
            true
        }

    internal companion object {
        internal const val PREFERENCES = "halotap.handoffs"
        private const val KEY_TOKEN = "token"
        private const val KEY_OCCURRED_AT = "occurredAt"
        private const val KEY_EARLIER_WAITING = "earlierWaiting"
        private const val KEY_RECALLED = "recalled"

        private val lock = Mutex()
    }
}
