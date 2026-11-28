package com.halotap.app.escalation

import kotlin.test.Test
import kotlin.test.assertEquals

class BreachReachTest {

    private val webhook = HttpEscalationConfig.Webhook(url = "https://example.test/hook")
    private val twilio = HttpEscalationConfig.Twilio(accountSid = "AC1", authToken = "t", fromNumber = "+1")

    private fun reach(
        contacts: Int = 2,
        watchTexts: Boolean = false,
        phoneTexts: Boolean? = null,
        channel: HttpEscalationConfig? = null,
    ) = BreachReach.wearOs(contacts, watchTexts, phoneTexts, channel)

    @Test
    fun aWatchWithItsOwnRadioTextsFromItself() {
        assertEquals(listOf(BreachReach.Line("Texts 2 contacts from this watch.")), reach(watchTexts = true))
    }

    @Test
    fun aWatchWithoutOneTextsThroughAPhoneThatMay() {
        assertEquals(
            listOf(BreachReach.Line("Texts 1 contact through your phone, when it is in reach or online.")),
            reach(contacts = 1, phoneTexts = true),
        )
    }

    @Test
    fun aWatchThatCanReachNoOneSaysSo() {
        assertEquals(true, reach(phoneTexts = false).single().warning)
        assertEquals(true, reach(phoneTexts = null).single().warning)
    }

    @Test
    fun noContactsIsAWarningWhateverTheRadios() {
        assertEquals(true, reach(contacts = 0, watchTexts = true).single().warning)
    }

    @Test
    fun aChannelIsAddedNeverSubstituted() {
        assertEquals(
            listOf(
                BreachReach.Line("Texts 2 contacts from this watch."),
                BreachReach.Line("Also posts to your webhook."),
            ),
            reach(watchTexts = true, channel = webhook),
        )
    }

    @Test
    fun aWebhookStillReachesSomeoneWithNoContacts() {
        assertEquals(
            BreachReach.Line("Posts to your webhook."),
            reach(contacts = 0, channel = webhook).last(),
        )
    }

    @Test
    fun twilioWithNoContactsTextsNoOne() {
        assertEquals(1, reach(contacts = 0, channel = twilio).size)
    }
}
