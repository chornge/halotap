package io.github.chornge.kmpeer

import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSError
import platform.WatchConnectivity.WCSession
import platform.WatchConnectivity.WCSessionActivationState
import platform.WatchConnectivity.WCSessionActivationStateActivated
import platform.WatchConnectivity.WCSessionDelegateProtocol
import platform.darwin.NSObject
import platform.objc.sel_registerName
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** What an app's own delegate saw. */
internal class Counts {
    var activations = 0
    var messages = 0
    var contexts = 0
}

/** A per-platform app delegate that implements activation, messages and contexts. */
internal expect fun recordingAppDelegate(counts: Counts): WCSessionDelegateProtocol

@OptIn(ExperimentalForeignApi::class)
class ForwardingTest {

    private class Events(override val forwardTarget: WCSessionDelegateProtocol?) : SessionEvents {
        var activations = 0
        var contexts = 0

        override fun activationCompleted(
            session: WCSession,
            state: WCSessionActivationState,
            error: NSError?,
        ) {
            activations++
        }

        override fun contextReceived(context: Map<Any?, *>) {
            contexts++
        }

        override fun counterpartChanged(session: WCSession) = Unit
    }

    private val session = WCSession.defaultSession
    private val didReceiveMessage = sel_registerName("session:didReceiveMessage:")

    @Test
    fun withNoAppDelegateAMessageIsNotAnswered() {
        val delegate = makeSessionDelegate(Events(forwardTarget = null))

        assertFalse(delegate.respondsToSelector(didReceiveMessage))
    }

    @Test
    fun aMessageGoesToTheAppsDelegate() {
        val counts = Counts()
        val delegate = makeSessionDelegate(Events(recordingAppDelegate(counts))) as NSObject

        assertTrue(delegate.respondsToSelector(didReceiveMessage))
        delegate.performSelector(didReceiveMessage, session, mapOf("ping" to "pong"))

        assertEquals(1, counts.messages)
    }

    @Test
    fun activationIsHandledAndAlsoForwarded() {
        val counts = Counts()
        val events = Events(recordingAppDelegate(counts))

        makeSessionDelegate(events).session(session, WCSessionActivationStateActivated, null)

        assertEquals(1, events.activations)
        assertEquals(1, counts.activations)
    }

    @Test
    fun theApplicationContextStaysWithKmpeer() {
        val counts = Counts()
        val events = Events(recordingAppDelegate(counts))

        makeSessionDelegate(events).session(session, didReceiveApplicationContext = mapOf<Any?, Any?>())

        assertEquals(1, events.contexts)
        assertEquals(0, counts.contexts)
    }
}
