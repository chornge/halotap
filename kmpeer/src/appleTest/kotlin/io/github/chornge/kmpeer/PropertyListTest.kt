package io.github.chornge.kmpeer

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCObjectVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import platform.Foundation.NSError
import platform.Foundation.NSNumber
import platform.Foundation.NSPropertyListBinaryFormat_v1_0
import platform.Foundation.NSPropertyListImmutable
import platform.Foundation.NSPropertyListSerialization
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** Binary, not XML: the bridging defects [toPropertyList] avoids only show in binary. */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
class PropertyListTest {

    private val path = "/app/settings"

    private fun overTheWire(payload: Map<String, Any?>): Map<String, Any?> = memScoped {
        val context = contextWith(emptyMap<Any?, Any?>(), path, payload.toPropertyList())
        val error = alloc<ObjCObjectVar<NSError?>>()

        val data = NSPropertyListSerialization.dataWithPropertyList(
            context,
            NSPropertyListBinaryFormat_v1_0,
            0u,
            error.ptr,
        )
        assertNotNull(data, "not a property list: ${error.value?.localizedDescription}")

        val back = NSPropertyListSerialization.propertyListWithData(
            data,
            NSPropertyListImmutable,
            null,
            error.ptr,
        )
        assertNotNull(back, "unreadable (${data.length} bytes): ${error.value?.localizedDescription}")
        val entry = (back as Map<*, *>)[path]
        assertNotNull(entry, "no $path in ${back.keys}")
        @Suppress("UNCHECKED_CAST")
        (entry as Map<Any?, *>).toPayload()
    }

    @Test
    fun anIntArrivesAsLong() {
        assertEquals(2L, overTheWire(mapOf("version" to 2))["version"])
    }

    @Test
    fun aLongKeepsEveryBit() {
        val stamp = 1_795_806_364_264L

        assertEquals(stamp, overTheWire(mapOf("stamp" to stamp))["stamp"])
    }

    @Test
    fun booleansStayBooleansAndAreNotMistakenForNumbers() {
        val back = overTheWire(mapOf("yes" to true, "no" to false, "one" to 1, "zero" to 0))

        assertEquals(true, back["yes"])
        assertEquals(false, back["no"])
        assertEquals(1L, back["one"])
        assertEquals(0L, back["zero"])
    }

    @Test
    fun aDoubleArrivesAsDouble() {
        assertEquals(2.5, overTheWire(mapOf("ratio" to 2.5))["ratio"])
    }

    @Test
    fun aWholeDoubleArrivesAsLong() {
        assertEquals(2L, overTheWire(mapOf("ratio" to 2.0))["ratio"])
    }

    // The types WatchConnectivity's own encoding hands back, which a property list never does.
    @Test
    fun anIntegerCarriedAsACharIsNotMistakenForABoolean() {
        val back = mapOf<Any?, Any?>(
            "minutes" to NSNumber(char = 32),
            "below" to NSNumber(char = -5),
            "on" to NSNumber(bool = true),
        ).toPayload()

        assertEquals(mapOf("minutes" to 32L, "below" to -5L, "on" to true), back)
    }

    @Test
    fun aWholeNumberArrivesAsLongWhicheverTypeCarriedIt() {
        val back = mapOf<Any?, Any?>(
            "big" to NSNumber(float = 5e9f),
            "whole" to NSNumber(int = 2),
            "short" to NSNumber(short = 200),
            "ratio" to NSNumber(double = 5.15),
        ).toPayload()

        assertEquals(mapOf("big" to 5_000_000_000L, "whole" to 2L, "short" to 200L, "ratio" to 5.15), back)
    }

    @Test
    fun stringsThatNeedEscapingArriveIntact() {
        val awkward = "quote \" backslash \\ newline \n tab \t bell \u0007 end"

        assertEquals(awkward, overTheWire(mapOf("s" to awkward, "l" to listOf(awkward)))["s"])
    }

    @Test
    fun stringsAndStringListsRoundTrip() {
        val back = overTheWire(
            mapOf(
                "message" to "Héllo — ✓",
                "names" to arrayOf("Ada", "Grace"),
                "empty" to emptyList<String>(),
            ),
        )

        assertEquals("Héllo — ✓", back["message"])
        assertEquals(listOf("Ada", "Grace"), back["names"])
        assertEquals(emptyList<String>(), back["empty"])
    }

    @Test
    fun publishingOnePathCarriesTheOthersAlong() {
        val none = emptyMap<Any?, Any?>()
        val first = contextWith(none, "/a", mapOf("n" to 1).toPropertyList())
        val both = contextWith(first, "/b", mapOf("n" to 2).toPropertyList())

        assertEquals(setOf<Any?>("/a", "/b"), both.keys)
        @Suppress("UNCHECKED_CAST")
        assertEquals(1L, (both["/a"] as Map<Any?, *>).toPayload()["n"])
    }

    @Test
    fun aNullNeverReachesTheWireBecauseAPropertyListCannotHoldOne() {
        val back = overTheWire(mapOf("url" to null, "kind" to "twilio"))

        assertNull(back["url"])
        assertEquals(setOf("kind"), back.keys)
    }
}
