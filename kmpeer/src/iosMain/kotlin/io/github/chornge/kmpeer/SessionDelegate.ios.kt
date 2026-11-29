package io.github.chornge.kmpeer

import platform.Foundation.NSError
import platform.WatchConnectivity.WCSession
import platform.WatchConnectivity.WCSessionActivationState
import platform.WatchConnectivity.WCSessionDelegateProtocol
import platform.darwin.NSObject

/** Separate from the watch's: iOS requires two delegate methods that are `__WATCHOS_UNAVAILABLE`. */
internal class PhoneSessionDelegate(private val events: SessionEvents) :
    NSObject(), WCSessionDelegateProtocol {

    override fun session(
        session: WCSession,
        activationDidCompleteWithState: WCSessionActivationState,
        error: NSError?,
    ) = events.activationCompleted(session, activationDidCompleteWithState, error)

    override fun session(session: WCSession, didReceiveApplicationContext: Map<Any?, *>) =
        events.contextReceived(didReceiveApplicationContext)

    override fun sessionWatchStateDidChange(session: WCSession) = events.counterpartChanged(session)

    /** The user is switching watches; nothing to do until the switch completes. */
    override fun sessionDidBecomeInactive(session: WCSession) = Unit

    /** Reactivates so the session attaches to the newly paired watch. */
    override fun sessionDidDeactivate(session: WCSession) = session.activateSession()
}

internal actual fun makeSessionDelegate(events: SessionEvents): WCSessionDelegateProtocol =
    PhoneSessionDelegate(events)

internal actual fun counterpartInstalled(session: WCSession): Boolean =
    session.paired && session.watchAppInstalled
