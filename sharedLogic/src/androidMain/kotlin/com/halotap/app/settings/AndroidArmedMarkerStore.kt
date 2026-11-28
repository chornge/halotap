package com.halotap.app.settings

import android.content.Context

/**
 * The armed marker in plain SharedPreferences, unencrypted so arming never waits on a Keystore
 * round trip.
 */
class AndroidArmedMarkerStore(
    context: Context,
    preferencesName: String = DEFAULT_PREFERENCES,
) : ArmedMarkerStore {

    private val preferences =
        context.applicationContext.getSharedPreferences(preferencesName, Context.MODE_PRIVATE)

    override fun save(sinceMillis: Long?) {
        val editor = preferences.edit()
        if (sinceMillis == null) editor.remove(KEY) else editor.putLong(KEY, sinceMillis)
        // commit, not apply: an incoming call can tear the activity down right after this, and a
        // queued write would be lost.
        editor.commit()
    }

    override fun load(): Long? =
        if (preferences.contains(KEY)) preferences.getLong(KEY, 0) else null

    private companion object {
        const val DEFAULT_PREFERENCES = "halotap.session"
        const val KEY = "armedSince"
    }
}
