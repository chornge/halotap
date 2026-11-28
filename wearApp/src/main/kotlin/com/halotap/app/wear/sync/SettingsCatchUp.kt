package com.halotap.app.wear.sync

import android.content.Context
import android.util.Log
import com.halotap.app.settings.SettingsStore
import com.halotap.app.settings.SettingsSync
import io.github.chornge.kmpeer.DataLayerLink
import io.github.chornge.kmpeer.PeerLink
import io.github.chornge.kmpeer.PeerLinkException

/**
 * Reads whatever the phone last published, on launch.
 *
 * The listener service covers changes made while the watch is reachable. This covers the rest:
 * the app installed after the contacts were chosen, the watch that was off, the delivery that
 * was dropped. Without it a user could set everything up on the phone, open the watch, and
 * find it had no contacts with nothing to indicate why.
 */
class SettingsCatchUp(context: Context) {

    private val link: PeerLink = DataLayerLink(context)

    /** True if anything from the phone was applied, so the caller knows to reload. */
    suspend fun refresh(store: SettingsStore): Boolean = try {
        val applied = link.received(SettingsSync.PATH).any { SettingsSync.apply(it, store) }
        if (applied) Log.i(TAG, "settings caught up from the phone")
        applied
    } catch (failure: PeerLinkException) {
        // Not fatal: the watch keeps whatever it already had, which may be nothing.
        // The setup screen is what tells the user they have no contacts, not this.
        Log.w(TAG, "could not reach the phone for settings", failure)
        false
    }

    private companion object {
        const val TAG = "HalotapSync"
    }
}
