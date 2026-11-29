package io.github.chornge.kmpeer

import platform.Foundation.NSError
import platform.WatchConnectivity.WCSession
import platform.WatchConnectivity.WCSessionActivationState
import platform.WatchConnectivity.WCSessionDelegateProtocol
import platform.darwin.NSObject

internal class WatchSessionDelegate(private val events: SessionEvents) :
    NSObject(), WCSessionDelegateProtocol {

    override fun session(
        session: WCSession,
        activationDidCompleteWithState: WCSessionActivationState,
        error: NSError?,
    ) = events.activationCompleted(session, activationDidCompleteWithState, error)

    override fun session(session: WCSession, didReceiveApplicationContext: Map<Any?, *>) =
        events.contextReceived(didReceiveApplicationContext)

    override fun sessionCompanionAppInstalledDidChange(session: WCSession) =
        events.counterpartChanged(session)
}

internal actual fun makeSessionDelegate(events: SessionEvents): WCSessionDelegateProtocol =
    WatchSessionDelegate(events)

internal actual fun counterpartInstalled(session: WCSession): Boolean =
    session.companionAppInstalled
