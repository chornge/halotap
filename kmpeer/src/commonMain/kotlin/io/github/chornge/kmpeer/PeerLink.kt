package io.github.chornge.kmpeer

import kotlin.coroutines.cancellation.CancellationException

/**
 * Latest-state sync between a phone app and its watch app.
 *
 * Each [path] holds one payload, and publishing replaces it: last write wins, and the other
 * side receives the newest value even if it was closed, off or out of range when it was sent.
 * That is the shape both platforms share -- a Wear OS `DataItem` and Apple's
 * `applicationContext` -- and the one that makes settings, tokens and "current state" sync
 * simple. It is not a message queue: two quick publishes may arrive as only the second.
 *
 * The same API works in both directions; which side is "the phone" is up to the app.
 *
 * Payloads are flat maps of the values in [Portable]; anything else is refused on the sending
 * side rather than lost on the wire.
 */
interface PeerLink {

    /**
     * Replaces what the other side holds at [path].
     *
     * Returns once the platform has accepted the payload for delivery, not once it has
     * arrived: neither platform reports arrival. Throws [PeerLinkException] if the platform
     * refuses it, and [IllegalArgumentException] if [payload] holds a value [Portable] cannot
     * carry.
     *
     * Annotated with every exception it can throw, because Swift sees only the ones listed:
     * anything else thrown from a suspend function crashes the app instead of reaching a
     * `catch`.
     */
    @Throws(
        PeerLinkException::class,
        IllegalArgumentException::class,
        IllegalStateException::class,
        CancellationException::class,
    )
    suspend fun publish(path: String, payload: Map<String, Any?>)

    /**
     * Every payload currently held at [path] from the other side -- at most one on Apple, one
     * per connected device on Wear OS. For catching up on launch, after anything that arrived
     * while the app was not listening.
     */
    @Throws(
        PeerLinkException::class,
        IllegalArgumentException::class,
        IllegalStateException::class,
        CancellationException::class,
    )
    suspend fun received(path: String): List<Map<String, Any?>>
}

/**
 * Called when a payload arrives at [path].
 *
 * Both platforms may deliver the same payload more than once -- after a reconnect, or on
 * Apple whenever any path in the app's context changes -- so handling one must be idempotent.
 */
fun interface PeerReceiver {
    fun onReceive(path: String, payload: Map<String, Any?>)
}

/** The platform refused a payload, or the link could not be activated. */
class PeerLinkException(message: String, cause: Throwable? = null) : Exception(message, cause)
