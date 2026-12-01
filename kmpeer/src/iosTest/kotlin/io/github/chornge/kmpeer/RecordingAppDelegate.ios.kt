package io.github.chornge.kmpeer

import kotlinx.cinterop.ObjCSignatureOverride
import platform.Foundation.NSError
import platform.WatchConnectivity.WCSession
import platform.WatchConnectivity.WCSessionActivationState
import platform.WatchConnectivity.WCSessionDelegateProtocol
import platform.darwin.NSObject

private class RecordingAppDelegate(private val counts: Counts) : NSObject(), WCSessionDelegateProtocol {

    override fun session(
        session: WCSession,
        activationDidCompleteWithState: WCSessionActivationState,
        error: NSError?,
    ) {
        counts.activations++
    }

    @ObjCSignatureOverride
    override fun session(session: WCSession, didReceiveMessage: Map<Any?, *>) {
        counts.messages++
    }

    @ObjCSignatureOverride
    override fun session(session: WCSession, didReceiveApplicationContext: Map<Any?, *>) {
        counts.contexts++
    }

    override fun sessionDidBecomeInactive(session: WCSession) = Unit

    override fun sessionDidDeactivate(session: WCSession) = Unit
}

internal actual fun recordingAppDelegate(counts: Counts): WCSessionDelegateProtocol =
    RecordingAppDelegate(counts)
