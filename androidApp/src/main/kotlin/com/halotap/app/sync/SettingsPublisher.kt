package com.halotap.app.sync

import android.content.Context
import android.util.Log
import com.halotap.app.settings.HalotapSettings
import com.halotap.app.settings.SettingsSync
import io.github.chornge.kmpeer.DataLayerLink
import io.github.chornge.kmpeer.PeerLink
import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.startCoroutine

/**
 * Pushes the phone's settings to the watch.
 *
 * The watch cannot gather emergency contacts itself — Wear OS has no contact picker — so
 * without this the alarm has nobody to reach. That made every other part of the escalation
 * path moot, which is why this is not a convenience feature.
 *
 * The Data Layer keeps the item and redelivers it whenever the devices reconnect, so a watch
 * that was off, unpaired or not yet installed still receives the current settings when it
 * comes back. There is no queue to manage and no retry to write. kmpeer sends it urgently:
 * the alternative is the system batching it for minutes, and a user who just added an
 * emergency contact reasonably expects the watch to know.
 */
class SettingsPublisher(context: Context) {

    private val link: PeerLink = DataLayerLink(context)

    /** Fire and forget: the outcome is logged, and the Data Layer redelivers on its own. */
    fun publish(settings: HalotapSettings, stampMillis: Long) {
        // Started with the stdlib alone, so the app needs no coroutine library for one call.
        suspend { link.publish(SettingsSync.PATH, SettingsSync.encode(settings, stampMillis)) }
            .startCoroutine(
                Continuation(EmptyCoroutineContext) { result ->
                    result.fold(
                        onSuccess = { Log.i(TAG, "settings pushed to the watch") },
                        onFailure = { failure -> Log.w(TAG, "settings push failed", failure) },
                    )
                },
            )
    }

    private companion object {
        const val TAG = "HalotapSync"
    }
}
