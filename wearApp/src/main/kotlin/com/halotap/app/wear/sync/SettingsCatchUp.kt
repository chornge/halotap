package com.halotap.app.wear.sync

import android.content.Context
import android.util.Log
import com.halotap.app.settings.SettingsStore
import com.halotap.app.settings.SettingsSync
import io.github.chornge.kmpeer.DataLayerLink
import io.github.chornge.kmpeer.PeerLink
import io.github.chornge.kmpeer.PeerLinkException

/**
 * Reads whatever the phone last published, on launch, covering anything the listener service
 * missed (the app installed later, the watch off or unreachable).
 */
class SettingsCatchUp(context: Context) {

    private val link: PeerLink = DataLayerLink(context)

    /** True if anything from the phone was applied, so the caller knows to reload. */
    suspend fun refresh(store: SettingsStore): Boolean = try {
        val newest = SettingsSync.newest(link.received(SettingsSync.PATH))
        val applied = newest != null && SettingsSync.apply(newest, store)
        if (applied) Log.i(TAG, "settings caught up from the phone")
        applied
    } catch (failure: PeerLinkException) {
        // Not fatal: the watch keeps whatever it already had.
        Log.w(TAG, "could not reach the phone for settings", failure)
        false
    }

    private companion object {
        const val TAG = "HalotapSync"
    }
}
