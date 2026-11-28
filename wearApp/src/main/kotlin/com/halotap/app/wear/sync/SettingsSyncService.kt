package com.halotap.app.wear.sync

import android.util.Log
import com.halotap.app.settings.KeystoreSettingsStore
import com.halotap.app.settings.SettingsSync
import io.github.chornge.kmpeer.PeerListenerService

/**
 * Writes settings the phone pushed into the watch's store. A service, not UI, so delivery
 * works while the watch app is closed.
 */
class SettingsSyncService : PeerListenerService() {

    override fun onReceive(path: String, payload: Map<String, Any?>) {
        if (path != SettingsSync.PATH) return

        val applied = SettingsSync.apply(payload, KeystoreSettingsStore(applicationContext))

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

    private companion object {
        const val TAG = "HalotapSync"
    }
}

private fun Map<String, Any?>.contactCount(): Int =
    (this[SettingsSync.KEY_CONTACT_NAMES] as? List<*>)?.size ?: 0
