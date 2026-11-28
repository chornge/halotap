package io.github.chornge.kmpeer

import platform.Foundation.NSError
import platform.WatchConnectivity.WCSession
import platform.WatchConnectivity.WCSessionActivationState
import platform.WatchConnectivity.WCSessionDelegateProtocol
import platform.darwin.NSObject

/**
 * The watch's WCSession delegate. Same as the iPhone's minus the two iOS-only methods, which
 * do not exist on watchOS -- see [PhoneSessionDelegate] in iosMain.
 */
internal class WatchSessionDelegate(private val events: SessionEvents) :
    NSObject(), WCSessionDelegateProtocol {

    override fun session(
        session: WCSession,
        activationDidCompleteWithState: WCSessionActivationState,
        error: NSError?,
    ) = events.activationCompleted(session, activationDidCompleteWithState, error)

    override fun session(session: WCSession, didReceiveApplicationContext: Map<Any?, *>) =
        events.contextReceived(didReceiveApplicationContext)
}

internal actual fun makeSessionDelegate(events: SessionEvents): WCSessionDelegateProtocol =
    WatchSessionDelegate(events)

/** The watch: the iPhone app is installed. */
internal actual fun counterpartInstalled(session: WCSession): Boolean =
    session.companionAppInstalled
