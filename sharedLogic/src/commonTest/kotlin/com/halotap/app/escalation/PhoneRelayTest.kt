package com.halotap.app.escalation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PhoneRelayTest {

    private val breach = RelayedBreach(token = 42, occurredAtMillis = 1_000_000, message = "Help.")

    @Test
    fun aBreachSurvivesTheRoundTrip() {
        assertEquals(breach, PhoneRelay.decodeBreach(PhoneRelay.encodeBreach(breach)))
    }

    @Test
    fun numbersAreReadWhicheverWidthTheTransportHandsBack() {
        val payload = PhoneRelay.encodeBreach(breach).toMutableMap()
        payload["version"] = 1L
        payload["token"] = 42

        assertEquals(breach, PhoneRelay.decodeBreach(payload))
    }

    @Test
    fun aNewerVersionIsRefusedRatherThanGuessedAt() {
        val payload = PhoneRelay.encodeBreach(breach) + ("version" to PhoneRelay.VERSION + 1)

        assertNull(PhoneRelay.decodeBreach(payload))
    }

    @Test
    fun aPayloadMissingAnythingIsRefused() {
        listOf("version", "token", "occurredAt", "message").forEach { key ->
            assertNull(PhoneRelay.decodeBreach(PhoneRelay.encodeBreach(breach) - key), "without $key")
        }
        assertNull(PhoneRelay.decodeBreach(PhoneRelay.encodeBreach(breach.copy(message = " "))))
    }

    @Test
    fun aRecallSurvivesTheRoundTrip() {
        val recall = RelayRecall(token = 42, occurredAtMillis = 1_000_000)

        assertEquals(recall, PhoneRelay.decodeRecall(PhoneRelay.encodeRecall(recall)))
    }

    @Test
    fun aPhoneThatOnlyKnowsBreachesRefusesARecallRatherThanTextingIt() {
        val recall = RelayRecall(token = 42, occurredAtMillis = 1_000_000)

        assertNull(PhoneRelay.decodeBreach(PhoneRelay.encodeRecall(recall)))
    }

    @Test
    fun aBreachIsNotMistakenForARecall() {
        assertNull(PhoneRelay.decodeRecall(PhoneRelay.encodeBreach(breach)))
    }

    @Test
    fun anOnTimeBreachIsSentInTheWatchsOwnWords() {
        val now = breach.occurredAtMillis + PhoneRelay.LATE_AFTER_MILLIS - 1

        assertEquals("Help.", PhoneRelay.textToSend(breach, now) { "never asked" })
    }

    @Test
    fun aLateBreachIsStillSentAndSaysWhenItWasRaised() {
        val now = breach.occurredAtMillis + PhoneRelay.LATE_AFTER_MILLIS

        assertEquals(
            "Help. (Raised at 2:14 PM; this text was delayed.)",
            PhoneRelay.textToSend(breach, now) { "2:14 PM" },
        )
    }

    @Test
    fun aWatchClockAheadOfThePhonesIsNotMistakenForLate() {
        val now = breach.occurredAtMillis - 60_000

        assertEquals("Help.", PhoneRelay.textToSend(breach, now) { "never asked" })
    }

    @Test
    fun theCapabilitySurvivesTheRoundTrip() {
        assertEquals(true, PhoneRelay.decodeCapability(PhoneRelay.encodeCapability(texts = true)))
        assertEquals(false, PhoneRelay.decodeCapability(PhoneRelay.encodeCapability(texts = false)))
        assertNull(PhoneRelay.decodeCapability(mapOf("version" to 99, "texts" to true)))
    }

    @Test
    fun eachResultSurvivesTheRoundTrip() {
        RelayOutcome.entries.forEach { outcome ->
            val result = RelayResult(token = 42, occurredAtMillis = 1_000_000, outcome = outcome)
            assertEquals(result, PhoneRelay.decodeResult(PhoneRelay.encodeResult(result)))
        }
    }

    @Test
    fun aResultIsReadWhicheverWidthTheTransportHandsBack() {
        val result = RelayResult(token = 42, occurredAtMillis = 1_000_000, outcome = RelayOutcome.TEXTED)
        val payload = PhoneRelay.encodeResult(result) + ("token" to 42) + ("occurredAt" to 1_000_000)

        assertEquals(result, PhoneRelay.decodeResult(payload))
    }

    @Test
    fun aResultFromANewerVersionOrWithAnUnknownOutcomeIsRefused() {
        val payload = PhoneRelay.encodeResult(RelayResult(42, 1_000_000, RelayOutcome.TEXTED))

        assertNull(PhoneRelay.decodeResult(payload + ("version" to PhoneRelay.VERSION + 1)))
        assertNull(PhoneRelay.decodeResult(payload + ("outcome" to "queued")))
        assertNull(PhoneRelay.decodeResult(payload - "token"))
        assertNull(PhoneRelay.decodeResult(payload - "occurredAt"))
    }

    @Test
    fun onlyAConfirmedSendCountsAsTexted() {
        assertEquals(RelayOutcome.TEXTED, RelayOutcome.of(EscalationOutcome.Sent))
        assertEquals(RelayOutcome.UNCONFIRMED, RelayOutcome.of(EscalationOutcome.Unconfirmed("no report")))
        assertEquals(RelayOutcome.FAILED, RelayOutcome.of(EscalationOutcome.Failed("no signal")))
        assertEquals(RelayOutcome.NO_CONTACTS, RelayOutcome.of(EscalationOutcome.NotConfigured))
    }
}
