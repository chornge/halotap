package io.github.chornge.kmpeer

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCObjectVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.toKString
import kotlinx.cinterop.value
import platform.Foundation.NSDictionary
import platform.Foundation.NSError
import platform.Foundation.NSJSONSerialization
import platform.Foundation.NSNumber
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.create
import platform.Foundation.dataUsingEncoding
import platform.Foundation.dictionaryWithDictionary

/**
 * A payload as the property list WatchConnectivity carries, after [Portable.outgoing].
 *
 * Throws [IllegalArgumentException] if a value is not portable.
 *
 * The dictionary is built by `NSJSONSerialization`, not by Kotlin. Two Kotlin/Native bridging
 * behaviours silently corrupt the *binary* property-list format (XML looks fine): a bridged
 * Kotlin `Map` or `List` cannot be read back, and any `NSNumber` that passes through Kotlin
 * loses its CoreFoundation Boolean type, so `true` is written as the integer 1.
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
fun Portable.toPropertyList(payload: Map<String, Any?>): Map<Any?, *> = memScoped {
    val json = outgoing(payload).toJson()
    val data = NSString.create(string = json).dataUsingEncoding(NSUTF8StringEncoding)
        ?: error("kmpeer could not encode a payload as UTF-8")
    val error = alloc<ObjCObjectVar<NSError?>>()
    @Suppress("UNCHECKED_CAST")
    NSJSONSerialization.JSONObjectWithData(data, 0u, error.ptr) as? Map<Any?, *>
        ?: error("kmpeer produced JSON Foundation could not read: ${error.value?.localizedDescription}")
}

/**
 * The whole application context with [path] set to [payload], as an `NSDictionary`; every
 * other path in [existing] is kept. [payload] must come from [toPropertyList].
 */
fun Portable.contextWith(existing: Map<Any?, *>, path: String, payload: Map<Any?, *>): Map<Any?, *> =
    NSDictionary.dictionaryWithDictionary(HashMap<Any?, Any?>(existing).apply { put(path, payload) })

/**
 * Property-list values that arrived over WatchConnectivity, as a payload in [Portable]'s shape.
 *
 * A property list stores a Boolean as an `NSNumber`; only its `objCType` tells the two apart.
 */
@OptIn(ExperimentalForeignApi::class)
fun Portable.fromPropertyList(raw: Map<Any?, *>): Map<String, Any?> =
    incoming(
        raw.mapValues { (_, value) ->
            if (value !is NSNumber) return@mapValues value
            when (value.objCType?.toKString()) {
                "c", "B" -> value.boolValue
                "f", "d" -> value.doubleValue
                else -> value.longLongValue
            }
        },
    )

private fun Map<String, Any>.toJson(): String = entries.joinToString(",", "{", "}") { (key, value) ->
    key.jsonString() + ":" + when (value) {
        is String -> value.jsonString()
        is Boolean, is Long -> value.toString()
        // Always has a decimal point or an exponent, so Foundation reads a double back.
        is Double -> value.toString()
        is List<*> -> value.joinToString(",", "[", "]") { (it as String).jsonString() }
        else -> error("unhandled portable value for \"$key\": ${value::class.simpleName}")
    }
}

private const val HEX = 16
private const val UNICODE_ESCAPE_DIGITS = 4

private fun String.jsonString(): String = buildString {
    append('"')
    this@jsonString.forEach { c ->
        when {
            c == '"' -> append("\\\"")
            c == '\\' -> append("\\\\")
            c < ' ' -> append("\\u").append(c.code.toString(HEX).padStart(UNICODE_ESCAPE_DIGITS, '0'))
            else -> append(c)
        }
    }
    append('"')
}
