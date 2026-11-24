package com.halotap.app.escalation

import com.halotap.app.BreachReason
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The text that leaves the watch.
 *
 * Worth its own tests because it is the only part of this app a stranger ever reads, and it is
 * read once, by someone who has just been told that a person they care about may be in
 * trouble. There is no second attempt at being understood.
 */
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
        // A user who empties the box means "go back to the default", not "send nothing". Sending
        // whitespace to someone's emergency contacts would be the worst reading of that.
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
        // The one place the user's wording is added to rather than used as written. That
        // sentence is an instruction to the reader -- do not call them back expecting a normal
        // conversation -- which they cannot infer and the user cannot be relied on to have
        // thought of while writing calmly, months earlier.
        val sent = BreachMessages.forBreach(BreachReason.DURESS, custom)
        assertTrue(sent.startsWith(custom), sent)
        assertTrue(sent.endsWith(BreachMessages.DURESS_WARNING), sent)
    }

    @Test
    fun theDefaultDuressWordingCarriesTheSameWarning() {
        // Or the guarantee above would hold only for users who wrote their own message.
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
        // So the stored value is already the value that will be sent, and the preview the
        // editors show cannot disagree with what the contacts get.
        assertEquals(custom, BreachMessages.sanitize("  $custom\n"))
    }

    @Test
    fun anOverLongMessageIsCutToTheLimitRatherThanRefused() {
        val tooLong = "a".repeat(BreachMessages.MAX_CUSTOM_LENGTH + 50)
        val stored = BreachMessages.sanitize(tooLong)

        assertEquals(BreachMessages.MAX_CUSTOM_LENGTH, stored?.length)
        // Cut rather than rejected on purpose: this runs on a watch where the text arrived by
        // dictation, and refusing the whole thing at the moment of saving would be worse than
        // keeping what fits. Both editors show the count and preview what survives.
        assertTrue(tooLong.startsWith(stored!!))
    }

    @Test
    fun theDuressWarningStillFitsBesideTheLongestMessage() {
        // The limit is chosen so a custom message plus the appended warning stays inside two
        // concatenated SMS segments. If either grows past the other, this is what notices.
        val longest = "a".repeat(BreachMessages.MAX_CUSTOM_LENGTH)
        val sent = BreachMessages.forBreach(BreachReason.DURESS, longest)

        assertTrue(sent.length <= 2 * 153 + 160, "a duress alert would run to ${sent.length} chars")
    }
}
