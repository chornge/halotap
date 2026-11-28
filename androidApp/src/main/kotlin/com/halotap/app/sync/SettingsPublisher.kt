package com.halotap.app.sync

import android.content.Context
import android.util.Log
import com.halotap.app.escalation.PhoneRelay
import com.halotap.app.settings.HalotapSettings
import com.halotap.app.settings.SettingsSync
import io.github.chornge.kmpeer.DataLayerLink
import io.github.chornge.kmpeer.PeerLink
import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.startCoroutine

class SettingsPublisher(context: Context) {

    private val link: PeerLink = DataLayerLink(context)

    /**
     * Fire and forget: the outcome is only logged. The Data Layer keeps the item and
     * redelivers it when the watch reconnects, so no retry is needed.
     */
    fun publish(settings: HalotapSettings, stampMillis: Long) {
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

    /** Tells the watch whether this phone may text for it, for the watch's settings screen. */
    fun publishTexting(allowed: Boolean) {
        suspend { link.publish(PhoneRelay.CAPABILITY_PATH, PhoneRelay.encodeCapability(allowed)) }
            .startCoroutine(
                Continuation(EmptyCoroutineContext) { result ->
                    result.onFailure { failure -> Log.w(TAG, "texting permission not shared", failure) }
                },
            )
    }

    private companion object {
        const val TAG = "HalotapSync"
    }
}
