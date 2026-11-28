package io.github.chornge.kmpeer

import platform.Foundation.NSError
import platform.WatchConnectivity.WCSession
import platform.WatchConnectivity.WCSessionActivationState
import platform.WatchConnectivity.WCSessionDelegateProtocol

/** What both platforms' WCSession delegates forward to. Implemented by [SessionLink]. */
internal interface SessionEvents {
    fun activationCompleted(session: WCSession, state: WCSessionActivationState, error: NSError?)
    fun contextReceived(context: Map<Any?, *>)
}

/** One delegate per platform, because iOS requires methods that watchOS does not have. */
internal expect fun makeSessionDelegate(events: SessionEvents): WCSessionDelegateProtocol

/**
 * Whether the counterpart app is installed: on the iPhone, a paired watch with the watch app
 * on it; on the watch, the iPhone app. The two platforms expose this through different,
 * mutually unavailable properties.
 */
internal expect fun counterpartInstalled(session: WCSession): Boolean
