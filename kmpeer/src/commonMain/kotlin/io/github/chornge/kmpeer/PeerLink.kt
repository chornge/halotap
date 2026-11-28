package io.github.chornge.kmpeer

import kotlin.coroutines.cancellation.CancellationException

/**
 * Latest-state sync between a phone app and its watch app, in either direction.
 *
 * Each path holds one payload and publishing replaces it: last write wins, and the other side
 * receives the newest value even if it was unreachable when it was sent. Not a message queue:
 * two quick publishes may arrive as only the second.
 *
 * Payloads are flat maps of the values in [Portable].
 */
interface PeerLink {

    /**
     * Replaces what the other side holds at [path].
     *
     * Returns once the platform has accepted the payload for delivery, not once it has
     * arrived. Throws [PeerLinkException] if the platform refuses it, and
     * [IllegalArgumentException] if [payload] holds a value [Portable] cannot carry.
     *
     * Every exception must be listed in `@Throws`: Swift crashes on any unlisted one.
     */
    @Throws(
        PeerLinkException::class,
        IllegalArgumentException::class,
        IllegalStateException::class,
        CancellationException::class,
    )
    suspend fun publish(path: String, payload: Map<String, Any?>)

    /**
     * Every payload the other side currently holds at [path]: at most one on Apple, one per
     * connected device on Wear OS. For catching up on launch.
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
 * Called when a payload arrives at a path.
 *
 * The same payload may be delivered more than once (after a reconnect, or on Apple whenever
 * any path changes), so handling must be idempotent.
 */
fun interface PeerReceiver {
    fun onReceive(path: String, payload: Map<String, Any?>)
}

/** The platform refused a payload, or the link could not be activated. */
class PeerLinkException(message: String, cause: Throwable? = null) : Exception(message, cause)
