package io.github.chornge.kmpeer

import com.google.android.gms.wearable.DataMap

/**
 * A payload as a [DataMap], after [Portable.outgoing] has validated and normalised it.
 *
 * Public so an app can test what it sends against a real `DataMap` without a paired device.
 */
fun Map<String, Any?>.toDataMap(): DataMap = DataMap().also { map ->
    Portable.outgoing(this).forEach { (key, value) ->
        when (value) {
            is String -> map.putString(key, value)
            is Boolean -> map.putBoolean(key, value)
            is Long -> map.putLong(key, value)
            is Double -> map.putDouble(key, value)
            is List<*> -> map.putStringArray(key, value.map { it as String }.toTypedArray())
            // Portable.outgoing returns nothing else; reaching this is a bug in kmpeer.
            else -> error("unhandled portable value for \"$key\": ${value::class.simpleName}")
        }
    }
}

/** A received [DataMap] as a payload, in [Portable]'s shape. */
fun DataMap.toPayload(): Map<String, Any?> =
    Portable.incoming(keySet().associateWith { key -> get<Any?>(key) })
