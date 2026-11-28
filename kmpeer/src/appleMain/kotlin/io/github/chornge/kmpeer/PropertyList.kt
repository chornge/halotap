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
 * A payload as a property list, which is all WatchConnectivity will carry.
 *
 * **The dictionary is built by Foundation, not by Kotlin.** Two Kotlin/Native bridging
 * behaviours each corrupt a payload silently, and only in the *binary* property-list format
 * the wire uses -- XML serialisation of the same values looks perfect:
 *
 * 1. A Kotlin `Map` or `List` handed to Objective-C arrives as a bridging wrapper, and a binary
 *    property list written from one cannot be read back at all.
 * 2. Every `NSNumber` that passes through Kotlin, even `kCFBooleanTrue` itself, comes back out
 *    as Kotlin/Native's own `NSNumber` subclass. The property-list writer recognises a Boolean
 *    only by its CoreFoundation type, so a Kotlin-held `true` is written as the integer 1.
 *
 * So the payload is encoded as JSON -- whose value types are exactly [Portable]'s -- and
 * `NSJSONSerialization` makes the dictionary, with genuine CoreFoundation Booleans and numbers
 * that never cross into Kotlin. `PropertyListTest` pins both behaviours.
 *
 * Public so an app can test its payloads against real property-list serialisation without a
 * paired watch.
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
 * The whole application context with [path] set to [payload], as a real `NSDictionary`.
 *
 * Apple keeps one context per app, so every other path already in [existing] is carried along
 * unchanged. Public for the same reason as [toPropertyList]: it is exactly what goes on the
 * wire. [payload] must come from [toPropertyList].
 */
fun Portable.contextWith(existing: Map<Any?, *>, path: String, payload: Map<Any?, *>): Map<Any?, *> =
    NSDictionary.dictionaryWithDictionary(HashMap<Any?, Any?>(existing).apply { put(path, payload) })

/**
 * Property-list values that arrived over WatchConnectivity, as a payload in [Portable]'s shape.
 *
 * A property list stores a Boolean as a number, so the number's encoding is what tells the two
 * apart: a Boolean reports `c` (or `B`), floating point `f` or `d`, anything else is an integer.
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

/** A [Portable.outgoing] payload as a JSON object. Only its value types need handling. */
private fun Map<String, Any>.toJson(): String = entries.joinToString(",", "{", "}") { (key, value) ->
    key.jsonString() + ":" + when (value) {
        is String -> value.jsonString()
        is Boolean, is Long -> value.toString()
        // Kotlin always writes a decimal point or an exponent, so Foundation reads a double back.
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
