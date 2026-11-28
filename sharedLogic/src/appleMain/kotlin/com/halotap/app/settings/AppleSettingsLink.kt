package com.halotap.app.settings

import com.halotap.app.escalation.HttpEscalationConfig
import io.github.chornge.kmpeer.PeerLinkException
import io.github.chornge.kmpeer.SessionLink
import platform.Foundation.NSDate
import platform.Foundation.NSLog
import platform.Foundation.timeIntervalSince1970
import kotlin.coroutines.cancellation.CancellationException

/**
 * Halotap's settings over WatchConnectivity, between the iPhone app and the Apple Watch app.
 *
 * Kept in Kotlin so a payload never crosses into Swift. A map that went Kotlin -> Swift ->
 * Kotlin would come back with its numbers re-boxed as plain `NSNumber`s, and [SettingsSync]
 * reading the version as a Kotlin number would then refuse every payload -- silently, which
 * for this app means a watch that never learns its alert channel.
 *
 * The iPhone owns exactly one thing, the bring-your-own channel, so it only ever sends
 * [SettingsSync.encodeChannel]. Everything else stays the watch's own.
 */
object AppleSettingsLink {

    /** On the iPhone, at launch. It receives nothing; this only starts the session. */
    fun startOnPhone() = SessionLink.activate { _, _ -> }

    /**
     * On the watch, at launch: applies whatever the iPhone sends into [store], then calls
     * [onApplied] (on the main queue) so the UI can reload. A context that arrived while the
     * app was closed is delivered just after this, so calling it late means hearing late.
     */
    fun startOnWatch(store: SettingsStore, onApplied: () -> Unit) = SessionLink.activate { path, payload ->
        if (path != SettingsSync.PATH) return@activate
        val applied = SettingsSync.apply(payload, store)
        // Never the endpoint itself: a webhook URL or Twilio token does not belong in a log.
        //
        // Two literals and no format arguments, on purpose. Kotlin/Native's variadic NSLog
        // segfaults when handed a Kotlin String for `%@` -- found on a paired simulator, where
        // the watch saved the channel and then crashed on the line that announced it.
        if (applied) {
            NSLog("HalotapSync: channel from the iPhone applied")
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
    suspend fun catchUp(store: SettingsStore): Boolean =
        SessionLink.received(SettingsSync.PATH).any { SettingsSync.apply(it, store) }
            .also { applied -> if (applied) NSLog("HalotapSync: caught up on the iPhone's channel") }

    /** On the iPhone: sends the channel. Null clears it on the watch. */
    @Throws(PeerLinkException::class, IllegalStateException::class, CancellationException::class)
    suspend fun publishChannel(http: HttpEscalationConfig?) {
        val stamp = (NSDate().timeIntervalSince1970 * MILLIS_PER_SECOND).toLong()
        SessionLink.publish(SettingsSync.PATH, SettingsSync.encodeChannel(http, stamp))
    }

    private const val MILLIS_PER_SECOND = 1000.0
}
