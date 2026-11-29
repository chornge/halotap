package io.github.chornge.kmpeer

import platform.Foundation.NSError
import platform.WatchConnectivity.WCSession
import platform.WatchConnectivity.WCSessionActivationState
import platform.WatchConnectivity.WCSessionDelegateProtocol

internal interface SessionEvents {
    fun activationCompleted(session: WCSession, state: WCSessionActivationState, error: NSError?)
    fun contextReceived(context: Map<Any?, *>)
    fun counterpartChanged(session: WCSession)
}

/** One delegate per platform, because iOS requires methods that watchOS does not have. */
internal expect fun makeSessionDelegate(events: SessionEvents): WCSessionDelegateProtocol

/** iOS and watchOS expose this through different, mutually unavailable properties. */
internal expect fun counterpartInstalled(session: WCSession): Boolean
