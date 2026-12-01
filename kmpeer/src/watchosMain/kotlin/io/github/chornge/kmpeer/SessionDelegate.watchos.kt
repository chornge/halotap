package io.github.chornge.kmpeer

import kotlinx.cinterop.COpaquePointer
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSError
import platform.WatchConnectivity.WCSession
import platform.WatchConnectivity.WCSessionActivationState
import platform.WatchConnectivity.WCSessionDelegateProtocol
import platform.darwin.NSObject

@OptIn(ExperimentalForeignApi::class)
internal class WatchSessionDelegate(private val events: SessionEvents) :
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

    override fun sessionCompanionAppInstalledDidChange(session: WCSession) {
        events.counterpartChanged(session)
        events.target("sessionCompanionAppInstalledDidChange:")
            ?.sessionCompanionAppInstalledDidChange(session)
    }
}

internal actual fun makeSessionDelegate(events: SessionEvents): WCSessionDelegateProtocol =
    WatchSessionDelegate(events)

internal actual fun counterpartInstalled(session: WCSession): Boolean =
    session.companionAppInstalled
