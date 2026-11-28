package com.halotap.app.settings

import android.content.Context

/** The stand-down penalty in plain SharedPreferences: two counters, not a secret. */
class AndroidStandDownPenaltyStore(
    context: Context,
    preferencesName: String = DEFAULT_PREFERENCES,
) : StandDownPenaltyStore {

    private val preferences =
        context.applicationContext.getSharedPreferences(preferencesName, Context.MODE_PRIVATE)

    override fun loadFailures(): Int = preferences.getInt(KEY_FAILURES, 0)

    override fun loadReadyAtMillis(): Long = preferences.getLong(KEY_READY_AT, 0L)

    // commit(), not apply(): a force-quit right after a wrong code must not lose the write.
    override fun save(failures: Int, readyAtMillis: Long) {
        preferences.edit()
            .putInt(KEY_FAILURES, failures)
            .putLong(KEY_READY_AT, readyAtMillis)
            .commit()
    }

    internal companion object {
        internal const val DEFAULT_PREFERENCES = "halotap.standdown"
        private const val KEY_FAILURES = "failures"
        private const val KEY_READY_AT = "readyAt"
    }
}
