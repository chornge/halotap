package io.github.chornge.kmpeer

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PortableTest {

    @Test
    fun integersOfEveryWidthLeaveAsLong() {
        val sent = Portable.outgoing(mapOf("b" to 1.toByte(), "s" to 2.toShort(), "i" to 3, "l" to 4L))

        assertEquals(mapOf("b" to 1L, "s" to 2L, "i" to 3L, "l" to 4L), sent)
    }

    @Test
    fun aNullIsDroppedRatherThanSent() {
        val sent = Portable.outgoing(mapOf("kept" to "yes", "gone" to null))

        assertEquals(setOf("kept"), sent.keys)
    }

    @Test
    fun stringArraysAndListsBothLeaveAsLists() {
        val sent = Portable.outgoing(mapOf("array" to arrayOf("a", "b"), "list" to listOf("c")))

        assertEquals(listOf("a", "b"), sent["array"])
        assertEquals(listOf("c"), sent["list"])
    }

    @Test
    fun anEmptyListSurvivesBecauseEmptyIsNotAbsent() {
        assertEquals(emptyList<String>(), Portable.outgoing(mapOf("names" to emptyArray<String>()))["names"])
    }

    @Test
    fun anUnportableValueIsRefusedOnTheSendingSideNamingTheKey() {
        val failure = assertFailsWith<IllegalArgumentException> {
            Portable.outgoing(mapOf("when" to Pair(1, 2)))
        }

        assertTrue("\"when\"" in failure.message.orEmpty(), failure.message)
    }

    @Test
    fun aListOfNonStringsIsRefused() {
        assertFailsWith<IllegalArgumentException> { Portable.outgoing(mapOf("ids" to listOf(1, 2))) }
    }

    @Test
    fun floatsLeaveAsDoubles() {
        assertEquals(1.5, Portable.outgoing(mapOf("f" to 1.5f))["f"])
    }

    @Test
    fun aNonFiniteNumberIsRefusedBecauseNotEveryPlatformCanSpellIt() {
        assertFailsWith<IllegalArgumentException> { Portable.outgoing(mapOf("x" to Double.NaN)) }
        assertFailsWith<IllegalArgumentException> {
            Portable.outgoing(mapOf("x" to Double.POSITIVE_INFINITY))
        }
    }

    @Test
    fun incomingNormalizesToTheSameShapeAsOutgoing() {
        val received = Portable.incoming(mapOf("v" to 2, "names" to arrayOf("a"), "on" to true))

        assertEquals(mapOf("v" to 2L, "names" to listOf("a"), "on" to true), received)
    }

    @Test
    fun incomingDeliversAWholeNumberAsLongOnEveryPlatform() {
        val received = Portable.incoming(
            mapOf("whole" to 2.0, "big" to 5.0e9, "ratio" to 2.5, "huge" to 1.0e19),
        )

        assertEquals(
            mapOf("whole" to 2L, "big" to 5_000_000_000L, "ratio" to 2.5, "huge" to 1.0e19),
            received,
        )
    }

    @Test
    fun incomingDropsWhatCouldNotHaveBeenSentRatherThanFailing() {
        val received = Portable.incoming(mapOf("ok" to "x", 7 to "non-string key", "odd" to Any()))

        assertEquals(mapOf<String, Any?>("ok" to "x"), received)
        assertFalse("odd" in received)
    }
}
