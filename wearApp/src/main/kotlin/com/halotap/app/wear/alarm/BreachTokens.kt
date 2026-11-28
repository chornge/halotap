package com.halotap.app.wear.alarm

import android.content.Context

/**
 * Which breach is open, and which one has been handled. The token is the challenge deadline:
 * unique per challenge and monotonic.
 */
class BreachTokens(
    context: Context,
    preferencesName: String = PREFERENCES,
) {

    private val preferences =
        context.applicationContext.getSharedPreferences(preferencesName, Context.MODE_PRIVATE)

    fun openToken(): Long = preferences.getLong(KEY_OPEN, 0L)

    fun handledToken(): Long = preferences.getLong(KEY_HANDLED, 0L)

    // commit(), not apply(): these must survive the process dying right after the write.
    fun open(token: Long) {
        preferences.edit().putLong(KEY_OPEN, token).commit()
    }

    fun clearOpen() {
        preferences.edit().remove(KEY_OPEN).commit()
    }

    fun markHandled(token: Long) {
        preferences.edit().putLong(KEY_HANDLED, token).commit()
    }

    internal companion object {
        internal const val PREFERENCES = "halotap.breaches"
        private const val KEY_OPEN = "current"
        private const val KEY_HANDLED = "lastHandled"
    }
}
