package com.halotap.app.wear.sync

import android.util.Log
import com.halotap.app.settings.KeystoreSettingsStore
import com.halotap.app.settings.SettingsSync
import io.github.chornge.kmpeer.PeerListenerService

/**
 * Receives settings the phone pushed and writes them into the watch's own store.
 *
 * A service rather than anything tied to the UI: the watch app is usually closed when the
 * user is editing contacts on their phone, and the Data Layer starts this process to deliver.
 * Arriving settings are written straight to the same encrypted store the alarm reads, so a
 * breach ten seconds later already has somewhere to go.
 */
class SettingsSyncService : PeerListenerService() {

    override fun onReceive(path: String, payload: Map<String, Any?>) {
        if (path != SettingsSync.PATH) return

        val applied = SettingsSync.apply(payload, KeystoreSettingsStore(applicationContext))

        // Counts only: who the contacts are never goes near a log.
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
