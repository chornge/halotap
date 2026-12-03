package com.halotap.app.settings

import com.halotap.app.escalation.HttpEscalationConfig
import io.github.chornge.kmpeer.Kmpeer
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

    private val link = SessionLink()

    /** [onConfirmed] runs on the main queue. */
    fun startOnPhone(onConfirmed: (Long) -> Unit) = Kmpeer.start { path, payload ->
        if (path != SettingsSync.APPLIED_PATH) return@start
        val stamp = SettingsSync.appliedStamp(payload) ?: return@start
        NSLog("HalotapSync: the watch confirmed the channel")
        onConfirmed(stamp)
    }

    /**
     * On the watch, at launch: applies whatever the iPhone sends into [store], then calls
     * [onApplied] on the main queue. A context that arrived while the app was closed is delivered
     * just after this is called.
     */
    fun startOnWatch(store: SettingsStore, onApplied: () -> Unit) = Kmpeer.start { path, payload ->
        if (path != SettingsSync.PATH) return@start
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
        val newest = SettingsSync.newest(link.received(SettingsSync.PATH)) ?: return false
        if (!SettingsSync.apply(newest, store)) return false
        NSLog("HalotapSync: caught up on the iPhone's channel")
        confirm(newest)
        return true
    }

    /** Null clears the watch's channel. Returns the stamp the watch confirms once applied. */
    @Throws(PeerLinkException::class, IllegalStateException::class, CancellationException::class)
    suspend fun publishChannel(http: HttpEscalationConfig?): Long {
        val stamp = (NSDate().timeIntervalSince1970 * MILLIS_PER_SECOND).toLong()
        link.publish(SettingsSync.PATH, SettingsSync.encodeChannel(http, stamp))
        return stamp
    }

    private fun confirm(payload: Map<String, Any?>) {
        val stamp = SettingsSync.stampOf(payload) ?: return
        suspend { link.publish(SettingsSync.APPLIED_PATH, SettingsSync.encodeApplied(stamp)) }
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
