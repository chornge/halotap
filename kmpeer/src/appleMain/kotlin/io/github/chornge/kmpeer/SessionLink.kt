package io.github.chornge.kmpeer

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCObjectVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import platform.Foundation.NSError
import platform.WatchConnectivity.WCSession
import platform.WatchConnectivity.WCSessionActivationState
import platform.WatchConnectivity.WCSessionActivationStateActivated
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import kotlin.coroutines.cancellation.CancellationException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.coroutines.suspendCoroutine

/**
 * [PeerLink] over WatchConnectivity, for an iPhone app and its Apple Watch app. The same
 * object on both sides.
 *
 * Built on `applicationContext`, which is WatchConnectivity's "latest state" channel: the
 * system delivers it after the sending app has exited, and the receiving app gets it at its
 * next launch if it was not running. Apple keeps only **one** context dictionary per app, so
 * each path is a key inside it, and publishing one path carries the others along unchanged.
 *
 * Call [activate] once, early -- at app launch -- before anything else. WCSession is a
 * process-wide singleton with a single delegate, so this is an object rather than a class.
 * All bookkeeping happens on the main queue, so it is safe to call from any thread, and
 * [PeerReceiver]s are called on the main queue too.
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
object SessionLink : PeerLink {

    private sealed interface State {
        data object Idle : State
        data object Activating : State
        data object Active : State
        data class Failed(val reason: String) : State
    }

    private var state: State = State.Idle
    private var receiver: PeerReceiver? = null
    private val waitingForActivation = mutableListOf<(Result<WCSession>) -> Unit>()

    private val events = object : SessionEvents {
        override fun activationCompleted(
            session: WCSession,
            state: WCSessionActivationState,
            error: NSError?,
        ) = onMain {
            val activated = state == WCSessionActivationStateActivated
            val outcome = if (activated) {
                Result.success(session)
            } else {
                val reason = "WatchConnectivity did not activate: " +
                    (error?.localizedDescription ?: "activation state $state")
                Result.failure(PeerLinkException(reason))
            }
            this@SessionLink.state = if (activated) State.Active else State.Failed(
                outcome.exceptionOrNull()?.message.orEmpty(),
            )
            val waiting = waitingForActivation.toList()
            waitingForActivation.clear()
            waiting.forEach { it(outcome) }
        }

        override fun contextReceived(context: Map<Any?, *>) = onMain { deliver(context) }
    }

    // WCSession holds its delegate weakly. This reference is the only thing keeping it alive.
    private val delegate = makeSessionDelegate(events)

    /** Whether this device can use WatchConnectivity at all. False on an iPad. */
    val isSupported: Boolean get() = WCSession.isSupported()

    /**
     * Whether the app on the other side is installed: on the iPhone, a paired watch with the
     * watch app on it; on the watch, the iPhone app. False until activation completes.
     */
    val isCounterpartInstalled: Boolean
        get() = state == State.Active && counterpartInstalled(WCSession.defaultSession)

    /**
     * Starts the session and routes arriving payloads to [receiver]. Call once, at launch:
     * a context that arrived while the app was not running is delivered just after
     * activation, so activating late means hearing about it late.
     */
    fun activate(receiver: PeerReceiver) = onMain {
        this.receiver = receiver
        if (state == State.Activating || state == State.Active) return@onMain
        if (!WCSession.isSupported()) {
            state = State.Failed("WatchConnectivity is not supported on this device")
            return@onMain
        }
        state = State.Activating
        WCSession.defaultSession.delegate = delegate
        WCSession.defaultSession.activateSession()
    }

    @Throws(
        PeerLinkException::class,
        IllegalArgumentException::class,
        IllegalStateException::class,
        CancellationException::class,
    )
    override suspend fun publish(path: String, payload: Map<String, Any?>) {
        // Converted first, on the caller's thread, so an unportable value throws right here.
        val values = Portable.toPropertyList(payload)
        val session = active()
        suspendCoroutine { continuation ->
            // Read-merge-write on one queue, so two publishes cannot drop each other's path.
            onMain { continuation.resumeWith(update(session, path, values)) }
        }
    }

    @Throws(
        PeerLinkException::class,
        IllegalArgumentException::class,
        IllegalStateException::class,
        CancellationException::class,
    )
    override suspend fun received(path: String): List<Map<String, Any?>> {
        val entry = active().receivedApplicationContext[path] as? Map<*, *>
            ?: return emptyList()
        @Suppress("UNCHECKED_CAST")
        return listOf(Portable.fromPropertyList(entry as Map<Any?, *>))
    }

    private suspend fun active(): WCSession = suspendCoroutine { continuation ->
        onMain {
            when (val current = state) {
                State.Active -> continuation.resume(WCSession.defaultSession)
                State.Activating -> waitingForActivation += { continuation.resumeWith(it) }
                State.Idle -> continuation.resumeWithException(
                    IllegalStateException("call SessionLink.activate() before using the link"),
                )
                is State.Failed -> continuation.resumeWithException(PeerLinkException(current.reason))
            }
        }
    }

    private fun update(session: WCSession, path: String, values: Map<Any?, *>): Result<Unit> =
        memScoped {
            val context = Portable.contextWith(session.applicationContext, path, values)
            val error = alloc<ObjCObjectVar<NSError?>>()
            if (session.updateApplicationContext(context, error.ptr)) {
                Result.success(Unit)
            } else {
                val reason = error.value?.localizedDescription ?: "no reason given"
                Result.failure(PeerLinkException("WatchConnectivity refused $path: $reason"))
            }
        }

    private fun deliver(context: Map<Any?, *>) {
        val target = receiver ?: return
        context.forEach { (path, value) ->
            if (path !is String || value !is Map<*, *>) return@forEach
            @Suppress("UNCHECKED_CAST")
            target.onReceive(path, Portable.fromPropertyList(value as Map<Any?, *>))
        }
    }

    private fun onMain(block: () -> Unit) = dispatch_async(dispatch_get_main_queue(), block)
}
