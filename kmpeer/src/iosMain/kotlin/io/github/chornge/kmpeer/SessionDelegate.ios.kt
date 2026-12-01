package io.github.chornge.kmpeer

import kotlinx.cinterop.COpaquePointer
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSError
import platform.WatchConnectivity.WCSession
import platform.WatchConnectivity.WCSessionActivationState
import platform.WatchConnectivity.WCSessionDelegateProtocol
import platform.darwin.NSObject

/** Separate from the watch's: iOS requires two delegate methods that are `__WATCHOS_UNAVAILABLE`. */
@OptIn(ExperimentalForeignApi::class)
internal class PhoneSessionDelegate(private val events: SessionEvents) :
    NSObject(), WCSessionDelegateProtocol {

    override fun respondsToSelector(aSelector: COpaquePointer?): Boolean =
        super.respondsToSelector(aSelector) || events.forwards(aSelector)

    override fun forwardingTargetForSelector(aSelector: COpaquePointer?): Any? =
        events.forwardingTarget(aSelector) ?: super.forwardingTargetForSelector(aSelector)

    override fun session(
        session: WCSession,
        activationDidCompleteWithState: WCSessionActivationState,
        error: NSError?,
    ) {
        events.activationCompleted(session, activationDidCompleteWithState, error)
        events.forwardTarget?.session(session, activationDidCompleteWithState, error)
    }

    // Not forwarded: kmpeer keeps every path inside the one application context.
    override fun session(session: WCSession, didReceiveApplicationContext: Map<Any?, *>) =
        events.contextReceived(didReceiveApplicationContext)

    override fun sessionWatchStateDidChange(session: WCSession) {
        events.counterpartChanged(session)
        events.target("sessionWatchStateDidChange:")?.sessionWatchStateDidChange(session)
    }

    /** The user is switching watches; nothing to do until the switch completes. */
    override fun sessionDidBecomeInactive(session: WCSession) {
        events.forwardTarget?.sessionDidBecomeInactive(session)
    }

    /** Reactivates so the session attaches to the newly paired watch. */
    override fun sessionDidDeactivate(session: WCSession) {
        session.activateSession()
        events.forwardTarget?.sessionDidDeactivate(session)
    }
}

internal actual fun makeSessionDelegate(events: SessionEvents): WCSessionDelegateProtocol =
    PhoneSessionDelegate(events)

internal actual fun counterpartInstalled(session: WCSession): Boolean =
    session.paired && session.watchAppInstalled
