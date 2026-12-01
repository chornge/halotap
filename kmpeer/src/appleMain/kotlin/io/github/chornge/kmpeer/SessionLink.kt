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
import platform.WatchConnectivity.WCErrorCodeCompanionAppNotInstalled
import platform.WatchConnectivity.WCErrorCodeDeviceNotPaired
import platform.WatchConnectivity.WCErrorCodeWatchAppNotInstalled
import platform.WatchConnectivity.WCSession
import platform.WatchConnectivity.WCSessionActivationState
import platform.WatchConnectivity.WCSessionActivationStateActivated
import platform.WatchConnectivity.WCSessionDelegateProtocol
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import kotlin.coroutines.cancellation.CancellationException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.coroutines.suspendCoroutine

/** The app's one WatchConnectivity session, which every [SessionLink] shares. */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
internal object Session {

    private sealed interface State {
        data object Idle : State
        data object Activating : State
        data object Active : State
        data class Failed(val reason: String) : State
    }

    private var state: State = State.Idle
    private var receiver: PeerReceiver? = null
    private val waitingForActivation = mutableListOf<(Result<WCSession>) -> Unit>()

    // Refused only because the other side is missing; sent once it is, as the Data Layer would.
    private var held: Map<Any?, *>? = null

    // Held strongly, unlike a delegate WCSession holds itself.
    private var forwardTo: WCSessionDelegateProtocol? = null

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
            this@Session.state = if (activated) State.Active else State.Failed(
                outcome.exceptionOrNull()?.message.orEmpty(),
            )
            val waiting = waitingForActivation.toList()
            waitingForActivation.clear()
            waiting.forEach { it(outcome) }
        }

        override fun contextReceived(context: Map<Any?, *>) = onMain { deliver(context) }

        override fun counterpartChanged(session: WCSession) = onMain { sendHeld(session) }

        override val forwardTarget: WCSessionDelegateProtocol? get() = forwardTo
    }

    // WCSession holds its delegate weakly; this reference keeps it alive.
    private val delegate = makeSessionDelegate(events)

    val isSupported: Boolean get() = WCSession.isSupported()

    val isCounterpartInstalled: Boolean
        get() = state == State.Active && counterpartInstalled(WCSession.defaultSession)

    fun activate(receiver: PeerReceiver, forwardTo: WCSessionDelegateProtocol?) = onMain {
        this.receiver = receiver
        this.forwardTo = forwardTo
        if (state == State.Activating || state == State.Active) return@onMain
        if (!WCSession.isSupported()) {
            state = State.Failed("WatchConnectivity is not supported on this device")
            return@onMain
        }
        state = State.Activating
        WCSession.defaultSession.delegate = delegate
        WCSession.defaultSession.activateSession()
    }

    suspend fun publish(path: String, payload: Map<String, Any?>) {
        // Converted before dispatching, so an unportable value throws to the caller.
        val values = payload.toPropertyList()
        val session = active()
        suspendCoroutine { continuation ->
            // Read-merge-write on one queue, so two publishes cannot drop each other's path.
            onMain { continuation.resumeWith(update(session, path, values)) }
        }
    }

    suspend fun received(path: String): List<Map<String, Any?>> {
        val entry = active().context("receivedApplicationContext")[path] as? Map<*, *>
            ?: return emptyList()
        @Suppress("UNCHECKED_CAST")
        return listOf((entry as Map<Any?, *>).toPayload())
    }

    private suspend fun active(): WCSession = suspendCoroutine { continuation ->
        onMain {
            when (val current = state) {
                State.Active -> continuation.resume(WCSession.defaultSession)
                State.Activating -> waitingForActivation += { continuation.resumeWith(it) }
                State.Idle -> continuation.resumeWithException(
                    IllegalStateException("call Kmpeer.start() before using the link"),
                )
                is State.Failed -> continuation.resumeWithException(PeerLinkException(current.reason))
            }
        }
    }

    private fun update(session: WCSession, path: String, values: Map<Any?, *>): Result<Unit> {
        // From the held context when there is one: applicationContext has not seen it.
        val context = contextWith(held ?: session.context("applicationContext"), path, values)
        val refusal = send(session, context)
        return when {
            refusal == null -> Result.success(Unit).also { held = null }
            refusal.code in counterpartMissing -> Result.success(Unit).also { held = context }
            else -> Result.failure(
                PeerLinkException("WatchConnectivity refused $path: ${refusal.localizedDescription}"),
            )
        }
    }

    private fun sendHeld(session: WCSession) {
        val context = held ?: return
        if (send(session, context) == null) held = null
    }

    /** Null once WatchConnectivity has taken [context]. */
    private fun send(session: WCSession, context: Map<Any?, *>): NSError? = memScoped {
        val error = alloc<ObjCObjectVar<NSError?>>()
        if (session.updateApplicationContext(context, error.ptr)) {
            null
        } else {
            error.value ?: NSError.errorWithDomain("WCErrorDomain", 0, null)
        }
    }

    private val counterpartMissing = setOf(
        WCErrorCodeDeviceNotPaired,
        WCErrorCodeWatchAppNotInstalled,
        WCErrorCodeCompanionAppNotInstalled,
    )

    private fun deliver(context: Map<Any?, *>) {
        val target = receiver ?: return
        context.forEach { (path, value) ->
            if (path !is String || value !is Map<*, *>) return@forEach
            @Suppress("UNCHECKED_CAST")
            target(path, (value as Map<Any?, *>).toPayload())
        }
    }

    private fun onMain(block: () -> Unit) = dispatch_async(dispatch_get_main_queue(), block)
}

/**
 * [PeerLink] over WatchConnectivity's application context, for an iPhone app and its Apple Watch
 * app. Every instance shares the app's one session, which [Kmpeer.start] activates: until then,
 * [publish] and [received] throw [IllegalStateException]. Apple keeps one context per app, so
 * each path is a key inside it and publishing one path carries the others along.
 *
 * A payload published while no watch is paired, or before the other app is installed, is held
 * while this app runs and sent once it is.
 */
class SessionLink : PeerLink {

    /** Whether this device can use WatchConnectivity at all. False on an iPad. */
    val isSupported: Boolean get() = Session.isSupported

    /**
     * Whether the app on the other side is installed: on the iPhone, a paired watch with the
     * watch app on it; on the watch, the iPhone app. False until the session has started.
     */
    val isCounterpartInstalled: Boolean get() = Session.isCounterpartInstalled

    @Throws(
        PeerLinkException::class,
        IllegalArgumentException::class,
        IllegalStateException::class,
        CancellationException::class,
    )
    override suspend fun publish(path: String, payload: Map<String, Any?>) = Session.publish(path, payload)

    @Throws(
        PeerLinkException::class,
        IllegalArgumentException::class,
        IllegalStateException::class,
        CancellationException::class,
    )
    override suspend fun received(path: String): List<Map<String, Any?>> = Session.received(path)
}

internal actual fun startReceiving(receiver: PeerReceiver) = Session.activate(receiver, forwardTo = null)

/**
 * [Kmpeer.start], for an app that also has its own WatchConnectivity delegate, for `sendMessage`
 * or transfers. WatchConnectivity allows one delegate per app, so pass it here instead of setting
 * it on `WCSession.defaultSession`, which would cut kmpeer off.
 *
 * [forwardingTo] receives every delegate call kmpeer does not implement, such as messages, user
 * info, files and reachability, and the activation and install changes kmpeer also handles. The
 * application context stays with kmpeer. Pass it on the first call, so it sees activation.
 */
fun Kmpeer.start(receiver: PeerReceiver, forwardingTo: WCSessionDelegateProtocol?) =
    Session.activate(receiver, forwardingTo)

/**
 * WatchConnectivity declares both context properties non-null, but they are nil on an iPhone with
 * no paired watch. Read directly, Kotlin/Native trusts the declaration and crashes on the nil, so
 * they are read through key-value coding, which returns a nullable value.
 */
private fun WCSession.context(key: String): Map<Any?, *> {
    @Suppress("UNCHECKED_CAST")
    return valueForKey(key) as? Map<Any?, *> ?: emptyMap<Any?, Any?>()
}
