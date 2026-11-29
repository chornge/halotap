package com.halotap.app.wear.sync

import android.util.Log
import com.halotap.app.settings.KeystoreSettingsStore
import com.halotap.app.settings.SettingsSync
import android.content.Context

object SettingsArrival {

    fun apply(context: Context, payload: Map<String, Any?>) {
        val applied = SettingsSync.apply(payload, KeystoreSettingsStore(context))

        // Counts only: never log who the contacts are.
        Log.i(
            TAG,
            if (applied) {
                "settings applied from the phone, ${payload.contactCount()} contact(s)"
            } else {
                "settings rejected: unusable payload"
            },
        )
    }

    private const val TAG = "HalotapSync"
}

private fun Map<String, Any?>.contactCount(): Int =
    (this[SettingsSync.KEY_CONTACT_NAMES] as? List<*>)?.size ?: 0
