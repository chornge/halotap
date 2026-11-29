package io.github.chornge.kmpeer

import kotlin.math.floor

internal object Portable {

    /** Throws [IllegalArgumentException] naming the key if a value is not in [PeerLink]'s table. */
    fun outgoing(payload: Map<String, Any?>): Map<String, Any> = buildMap {
        payload.forEach { (key, value) ->
            val normalized = value?.let { normalize(it) ?: refuse(key, it) } ?: return@forEach
            put(key, normalized)
        }
    }

    /**
     * Normalizes what a transport delivered into the shape in the table above, dropping
     * non-string keys and unportable values.
     */
    fun incoming(raw: Map<*, *>): Map<String, Any?> = buildMap {
        raw.forEach { (key, value) ->
            if (key !is String) return@forEach
            value?.let { normalize(it) }?.let { put(key, it.wholeAsLong()) }
        }
    }

    // WatchConnectivity re-encodes each number in the smallest type that holds it exactly, so 2.0
    // arrives as an integer and 5,000,000,000 as a float. Only whether a number is whole survives,
    // so every platform delivers a whole one as Long.
    private fun Any.wholeAsLong(): Any =
        if (this is Double && this == floor(this) && this in longRange) toLong() else this

    private val longRange = Long.MIN_VALUE.toDouble()..<Long.MAX_VALUE.toDouble()

    private fun normalize(value: Any): Any? = when (value) {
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
