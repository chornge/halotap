package io.github.chornge.kmpeer

import com.google.android.gms.wearable.DataMap

/**
 * A payload as the [DataMap] the Data Layer carries, for testing a payload against the format it
 * travels in. Throws [IllegalArgumentException] if a value is not portable.
 */
fun Map<String, Any?>.toDataMap(): DataMap = DataMap().also { map ->
    Portable.outgoing(this).forEach { (key, value) ->
        when (value) {
            is String -> map.putString(key, value)
            is Boolean -> map.putBoolean(key, value)
            is Long -> map.putLong(key, value)
            is Double -> map.putDouble(key, value)
            is List<*> -> map.putStringArray(key, value.map { it as String }.toTypedArray())
            else -> error("unhandled portable value for \"$key\": ${value::class.simpleName}")
        }
    }
}

/** A received [DataMap] as a payload. */
fun DataMap.toPayload(): Map<String, Any?> =
    Portable.incoming(keySet().associateWith { key -> get<Any?>(key) })
