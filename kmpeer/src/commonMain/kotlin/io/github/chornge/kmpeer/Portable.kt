package io.github.chornge.kmpeer

/**
 * The values a payload can carry, and the one shape they arrive in on either platform.
 *
 * | Sent as                          | Arrives as      |
 * |----------------------------------|-----------------|
 * | `String`                         | `String`        |
 * | `Boolean`                        | `Boolean`       |
 * | `Byte`, `Short`, `Int`, `Long`   | `Long`          |
 * | `Float`, `Double` (finite)       | `Double`        |
 * | `List<String>`, `Array<String>`  | `List<String>`  |
 * | `null`                           | key absent      |
 *
 * Integers always arrive as `Long` because Apple's property-list wire format cannot tell an
 * `Int` from a `Long`; normalising both platforms to one answer means a receiver written for
 * one cannot break on the other. Read integers as `(value as? Number)?.toInt()`, or as `Long`.
 *
 * A `null` is dropped rather than sent, because a property list cannot hold one. Absent is the
 * only way to say "nothing" that survives both platforms.
 */
object Portable {

    /**
     * Validates and normalises a payload for sending.
     *
     * Throws [IllegalArgumentException] naming the key if a value is not one of the types
     * above, so the mistake surfaces on the sender's side instead of as a silent loss on the
     * wire.
     */
    fun outgoing(payload: Map<String, Any?>): Map<String, Any> = buildMap {
        payload.forEach { (key, value) ->
            val normalised = value?.let { normalise(it) ?: refuse(key, it) } ?: return@forEach
            put(key, normalised)
        }
    }

    /**
     * Normalises what a transport delivered into the shape in the table above.
     *
     * Keys that are not strings, and values that are not portable, are dropped: they cannot
     * have come from [outgoing], so they belong to someone else sharing the transport.
     */
    fun incoming(raw: Map<*, *>): Map<String, Any?> = buildMap {
        raw.forEach { (key, value) ->
            if (key !is String) return@forEach
            value?.let { normalise(it) }?.let { put(key, it) }
        }
    }

    private fun normalise(value: Any): Any? = when (value) {
        is String, is Boolean -> value
        is Byte, is Short, is Int, is Long -> (value as Number).toLong()
        // NaN and infinity have no JSON or property-list spelling that every platform reads.
        is Float, is Double -> (value as Number).toDouble().takeIf { it.isFinite() }
        is Array<*> -> value.asList().asStrings()
        is List<*> -> value.asStrings()
        else -> null
    }

    private fun List<*>.asStrings(): List<String>? =
        if (all { it is String }) map { it as String } else null

    private fun refuse(key: String, value: Any): Nothing =
        throw IllegalArgumentException(
            "kmpeer cannot carry \"$key\": ${value::class.simpleName} is not a portable value " +
                "(String, Boolean, integer, finite floating point, or a list of strings)",
        )
}
