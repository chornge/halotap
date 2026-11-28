package io.github.chornge.kmpeer

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCObjectVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import platform.Foundation.NSError
import platform.Foundation.valueForKey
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
 * [PeerLink] over WatchConnectivity's `applicationContext`, for an iPhone app and its Apple
 * Watch app; the same object on both sides. An object because WCSession is a process-wide
 * singleton with one delegate.
 *
 * Apple keeps one context per app, so each path is a key inside it and publishing one path
 * carries the others along.
 *
 * Call [activate] once at launch. [publish] and [received] wait for activation to finish; they
 * throw [IllegalStateException] if [activate] was never called and [PeerLinkException] if
 * activation failed. Safe to call from any thread; [PeerReceiver]s are called on the main queue.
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

    // WCSession holds its delegate weakly; this reference keeps it alive.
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
     * Starts the session and routes arriving payloads to [receiver]. Call at launch: a context
     * that arrived while the app was not running is delivered just after activation.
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
        // Converted before dispatching, so an unportable value throws to the caller.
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
        val entry = active().context("receivedApplicationContext")[path] as? Map<*, *>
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
            val context = Portable.contextWith(session.context("applicationContext"), path, values)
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

/**
 * WatchConnectivity declares both context properties non-null, but they are nil on an iPhone with
 * no paired watch. Read directly, Kotlin/Native trusts the declaration and crashes on the nil, so
 * they are read through key-value coding, which returns a nullable value.
 */
private fun WCSession.context(key: String): Map<Any?, *> {
    @Suppress("UNCHECKED_CAST")
    return valueForKey(key) as? Map<Any?, *> ?: emptyMap<Any?, Any?>()
}
