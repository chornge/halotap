package io.github.chornge.kmpeer

import platform.Foundation.NSError
import platform.WatchConnectivity.WCSession
import platform.WatchConnectivity.WCSessionActivationState
import platform.WatchConnectivity.WCSessionDelegateProtocol
import platform.darwin.NSObject

/**
 * The iPhone's WCSession delegate.
 *
 * Separate from the watch's because iOS *requires* two methods watchOS does not have at all
 * (`sessionDidBecomeInactive`, `sessionDidDeactivate` are `__WATCHOS_UNAVAILABLE`), so one
 * shared class could not satisfy both. Everything else forwards to [SessionEvents].
 */
internal class PhoneSessionDelegate(private val events: SessionEvents) :
    NSObject(), WCSessionDelegateProtocol {

    override fun session(
        session: WCSession,
        activationDidCompleteWithState: WCSessionActivationState,
        error: NSError?,
    ) = events.activationCompleted(session, activationDidCompleteWithState, error)

    override fun session(session: WCSession, didReceiveApplicationContext: Map<Any?, *>) =
        events.contextReceived(didReceiveApplicationContext)

    /** The user is switching watches. Nothing to do until the switch completes. */
    override fun sessionDidBecomeInactive(session: WCSession) = Unit

    /**
     * The old watch is gone. Apple's documented pattern is to activate again so the session
     * attaches to the newly paired watch; without this the phone stays deaf until relaunch.
     */
    override fun sessionDidDeactivate(session: WCSession) = session.activateSession()
}

internal actual fun makeSessionDelegate(events: SessionEvents): WCSessionDelegateProtocol =
    PhoneSessionDelegate(events)

/** The iPhone: a watch is paired and the watch app is on it. */
internal actual fun counterpartInstalled(session: WCSession): Boolean =
    session.paired && session.watchAppInstalled
