package io.github.chornge.kmpeer

import com.google.android.gms.wearable.DataMap
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse

/** Through the bytes the Data Layer sends, not just the in-memory map. */
class DataMapsTest {

    private fun overTheWire(payload: Map<String, Any?>): Map<String, Any?> =
        DataMap.fromByteArray(payload.toDataMap().toByteArray()).toPayload()

    @Test
    fun everyPortableTypeArrivesInItsOneShape() {
        val received = overTheWire(
            mapOf(
                "string" to "Ada",
                "boolean" to true,
                "byte" to 1.toByte(),
                "short" to 2.toShort(),
                "int" to 3,
                "long" to 4L,
                "float" to 1.5f,
                "double" to 2.5,
                "list" to listOf("a", "b"),
                "array" to arrayOf("c", "d"),
            ),
        )

        assertEquals(
            mapOf(
                "string" to "Ada",
                "boolean" to true,
                "byte" to 1L,
                "short" to 2L,
                "int" to 3L,
                "long" to 4L,
                "float" to 1.5,
                "double" to 2.5,
                "list" to listOf("a", "b"),
                "array" to listOf("c", "d"),
            ),
            received,
        )
    }

    @Test
    fun anEmptyListArrivesAsAnEmptyListNotAbsent() {
        val empty = mapOf("contacts" to emptyList<String>())

        assertEquals(empty, overTheWire(empty))
    }

    @Test
    fun aNullIsDroppedRatherThanSent() {
        val received = overTheWire(mapOf("kept" to "yes", "dropped" to null))

        assertEquals(mapOf("kept" to "yes"), received)
        assertFalse("dropped" in received)
    }

    @Test
    fun anUnportableValueIsRefusedOnTheSendingSide() {
        assertFailsWith<IllegalArgumentException> { mapOf("nested" to mapOf("a" to 1)).toDataMap() }
        assertFailsWith<IllegalArgumentException> { mapOf("numbers" to listOf(1, 2)).toDataMap() }
        assertFailsWith<IllegalArgumentException> { mapOf("nan" to Double.NaN).toDataMap() }
    }

    @Test
    fun theExtremesOfEachNumberSurvive() {
        val extremes = mapOf("max" to Long.MAX_VALUE, "min" to Long.MIN_VALUE, "tiny" to Double.MIN_VALUE)

        assertEquals(extremes, overTheWire(extremes))
    }
}
