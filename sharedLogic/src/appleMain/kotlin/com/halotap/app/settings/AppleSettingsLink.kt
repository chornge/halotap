package com.halotap.app.settings

import com.halotap.app.escalation.HttpEscalationConfig
import io.github.chornge.kmpeer.PeerLinkException
import io.github.chornge.kmpeer.SessionLink
import platform.Foundation.NSDate
import platform.Foundation.NSLog
import platform.Foundation.timeIntervalSince1970
import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.cancellation.CancellationException
import kotlin.coroutines.startCoroutine

/**
 * Halotap's settings over WatchConnectivity, between the iPhone app and the Apple Watch app.
 *
 * Payloads stay on the Kotlin side end to end, so their values never pass through Swift's
 * number bridging.
 */
object AppleSettingsLink {

    /** [onConfirmed] runs on the main queue. */
    fun startOnPhone(onConfirmed: (Long) -> Unit) = SessionLink.activate { path, payload ->
        if (path != SettingsSync.APPLIED_PATH) return@activate
        val stamp = SettingsSync.appliedStamp(payload) ?: return@activate
        NSLog("HalotapSync: the watch confirmed the channel")
        onConfirmed(stamp)
    }

    /**
     * On the watch, at launch: applies whatever the iPhone sends into [store], then calls
     * [onApplied] on the main queue. A context that arrived while the app was closed is delivered
     * just after this is called.
     */
    fun startOnWatch(store: SettingsStore, onApplied: () -> Unit) = SessionLink.activate { path, payload ->
        if (path != SettingsSync.PATH) return@activate
        val applied = SettingsSync.apply(payload, store)
        // Never log the endpoint: a webhook URL or Twilio token does not belong in a log.
        // Literal-only NSLog: Kotlin/Native's variadic NSLog segfaults on a Kotlin String argument.
        if (applied) {
            NSLog("HalotapSync: channel from the iPhone applied")
            confirm(payload)
            onApplied()
        } else {
            NSLog("HalotapSync: channel from the iPhone rejected")
        }
    }

    /**
     * On the watch, at launch: applies what the iPhone last sent, for anything that arrived
     * before [startOnWatch] was listening. True if something was applied.
     */
    @Throws(PeerLinkException::class, IllegalStateException::class, CancellationException::class)
    suspend fun catchUp(store: SettingsStore): Boolean {
        val applied = SessionLink.received(SettingsSync.PATH).filter { SettingsSync.apply(it, store) }
        if (applied.isEmpty()) return false
        NSLog("HalotapSync: caught up on the iPhone's channel")
        applied.forEach(::confirm)
        return true
    }

    /** Null clears the watch's channel. Returns the stamp the watch confirms once applied. */
    @Throws(PeerLinkException::class, IllegalStateException::class, CancellationException::class)
    suspend fun publishChannel(http: HttpEscalationConfig?): Long {
        val stamp = (NSDate().timeIntervalSince1970 * MILLIS_PER_SECOND).toLong()
        SessionLink.publish(SettingsSync.PATH, SettingsSync.encodeChannel(http, stamp))
        return stamp
    }

    private fun confirm(payload: Map<String, Any?>) {
        val stamp = SettingsSync.stampOf(payload) ?: return
        suspend { SessionLink.publish(SettingsSync.APPLIED_PATH, SettingsSync.encodeApplied(stamp)) }
            .startCoroutine(
                Continuation(EmptyCoroutineContext) { result ->
                    if (result.isSuccess) {
                        NSLog("HalotapSync: told the iPhone the channel arrived")
                    } else {
                        NSLog("HalotapSync: could not tell the iPhone the channel arrived")
                    }
                },
            )
    }

    private const val MILLIS_PER_SECOND = 1000.0
}
