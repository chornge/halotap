package io.github.chornge.kmpeer

import kotlin.coroutines.cancellation.CancellationException

/**
 * Latest-state sync between a phone app and its watch app, in either direction.
 *
 * Each path holds one payload and publishing replaces it: last write wins, and the other side
 * receives the newest value even if it was unreachable when it was sent. Not a message queue:
 * two quick publishes may arrive as only the second.
 *
 * Payloads are flat maps of these values, and arrive in one shape on either platform:
 *
 * | Sent as                          | Arrives as                        |
 * |----------------------------------|-----------------------------------|
 * | `String`                         | `String`                          |
 * | `Boolean`                        | `Boolean`                         |
 * | `Byte`, `Short`, `Int`, `Long`   | `Long`                            |
 * | `Float`, `Double` (finite)       | `Double`, or `Long` when whole    |
 * | `List<String>`, `Array<String>`  | `List<String>`                    |
 * | `null`                           | key absent                        |
 *
 * Numbers arrive by value because WatchConnectivity keeps a number's value but not its type, and
 * a `null` is dropped because a property list cannot hold one.
 */
interface PeerLink {

    /**
     * Replaces what the other side holds at [path].
     *
     * Returns once the platform has accepted the payload for delivery, not once it has
     * arrived. Throws [PeerLinkException] if the platform refuses it, and
     * [IllegalArgumentException] if [payload] holds a value outside the table above.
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
     * Every payload held at [path], for catching up on launch: on Apple, at most one, from the
     * other side; on Wear OS, one per device that published there, this one included.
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
typealias PeerReceiver = (path: String, payload: Map<String, Any?>) -> Unit

/** The platform refused a payload, or the link could not be activated. */
class PeerLinkException(message: String, cause: Throwable? = null) : Exception(message, cause)
