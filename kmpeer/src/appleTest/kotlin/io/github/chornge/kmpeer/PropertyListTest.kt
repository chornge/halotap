package io.github.chornge.kmpeer

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCObjectVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import platform.Foundation.NSError
import platform.Foundation.NSPropertyListBinaryFormat_v1_0
import platform.Foundation.NSPropertyListImmutable
import platform.Foundation.NSPropertyListSerialization
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * The wire, without a paired watch.
 *
 * WatchConnectivity accepts only property-list types and moves them as a serialised property
 * list, so binary property-list serialisation is the same gate a payload has to pass. Each
 * test builds the context exactly as [SessionLink] does -- the payload nested under its path
 * in one outer dictionary -- serialises it, reads it back, and unpacks it the way the
 * receiving side does.
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
class PropertyListTest {

    private val path = "/app/settings"

    private fun overTheWire(payload: Map<String, Any?>): Map<String, Any?> = memScoped {
        val context = Portable.contextWith(emptyMap<Any?, Any?>(), path, Portable.toPropertyList(payload))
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
        Portable.fromPropertyList(entry as Map<Any?, *>)
    }

    @Test
    fun anIntArrivesAsLong() {
        // The case that broke `as? Int` readers: a property list cannot tell Int from Long.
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
    fun aWholeDoubleIsNotMistakenForAnInteger() {
        assertEquals(2.0, overTheWire(mapOf("ratio" to 2.0))["ratio"])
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
        // Apple keeps one context per app; replacing it wholesale would silently erase every
        // other path the app had published.
        val none = emptyMap<Any?, Any?>()
        val first = Portable.contextWith(none, "/a", Portable.toPropertyList(mapOf("n" to 1)))
        val both = Portable.contextWith(first, "/b", Portable.toPropertyList(mapOf("n" to 2)))

        assertEquals(setOf<Any?>("/a", "/b"), both.keys)
        @Suppress("UNCHECKED_CAST")
        assertEquals(1L, Portable.fromPropertyList(both["/a"] as Map<Any?, *>)["n"])
    }

    @Test
    fun aNullNeverReachesTheWireBecauseAPropertyListCannotHoldOne() {
        val back = overTheWire(mapOf("url" to null, "kind" to "twilio"))

        assertNull(back["url"])
        assertEquals(setOf("kind"), back.keys)
    }
}
