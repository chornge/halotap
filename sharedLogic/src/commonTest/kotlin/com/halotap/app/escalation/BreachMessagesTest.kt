package com.halotap.app.escalation

import com.halotap.app.BreachReason
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BreachMessagesTest {

    private val custom = "This is Dana. I walk home past the station. Call me before anyone else."

    @Test
    fun noMessageMeansTheBuiltInWording() {
        BreachReason.entries.forEach { reason ->
            assertEquals(BreachMessages.default(reason), BreachMessages.forBreach(reason, null))
        }
    }

    @Test
    fun aBlankMessageIsNotAMessage() {
        listOf("", "   ", "\n\t ").forEach { blank ->
            assertNull(BreachMessages.sanitize(blank))
            assertEquals(
                BreachMessages.default(BreachReason.WRONG_SECRET),
                BreachMessages.forBreach(BreachReason.WRONG_SECRET, blank),
            )
        }
    }

    @Test
    fun anOrdinaryBreachSendsExactlyWhatTheUserWrote() {
        listOf(BreachReason.WRONG_SECRET, BreachReason.DEADLINE_PASSED).forEach { reason ->
            assertEquals(custom, BreachMessages.forBreach(reason, custom))
        }
    }

    @Test
    fun aDuressBreachAlwaysCarriesTheDuressWarning() {
        val sent = BreachMessages.forBreach(BreachReason.DURESS, custom)
        assertTrue(sent.startsWith(custom), sent)
        assertTrue(sent.endsWith(BreachMessages.DURESS_WARNING), sent)
    }

    @Test
    fun theDefaultDuressWordingCarriesTheSameWarning() {
        assertTrue(
            BreachMessages.default(BreachReason.DURESS).endsWith(BreachMessages.DURESS_WARNING),
        )
    }

    @Test
    fun theWarningIsNotRunIntoTheUsersOwnSentence() {
        assertEquals(
            "Help me. ${BreachMessages.DURESS_WARNING}",
            BreachMessages.forBreach(BreachReason.DURESS, "Help me"),
        )
        // Already punctuated, so nothing is added.
        listOf("Help me.", "Help me!", "Help me?").forEach { written ->
            assertEquals(
                "$written ${BreachMessages.DURESS_WARNING}",
                BreachMessages.forBreach(BreachReason.DURESS, written),
            )
        }
    }

    @Test
    fun surroundingWhitespaceIsTakenOffBeforeItIsStored() {
        assertEquals(custom, BreachMessages.sanitize("  $custom\n"))
    }

    @Test
    fun anOverLongMessageIsCutToTheLimitRatherThanRefused() {
        val tooLong = "a".repeat(BreachMessages.MAX_CUSTOM_LENGTH + 50)
        val stored = BreachMessages.sanitize(tooLong)

        assertEquals(BreachMessages.MAX_CUSTOM_LENGTH, stored?.length)
        assertTrue(tooLong.startsWith(stored!!))
    }

    @Test
    fun theDuressWarningStillFitsBesideTheLongestMessage() {
        val longest = "a".repeat(BreachMessages.MAX_CUSTOM_LENGTH)
        val sent = BreachMessages.forBreach(BreachReason.DURESS, longest)

        assertTrue(sent.length <= 2 * 153 + 160, "a duress alert would run to ${sent.length} chars")
    }
}
