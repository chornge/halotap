package com.halotap.app.escalation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

class ChannelFormTest {

    @Test
    fun noneIsAValidChoiceThatClearsTheChannel() {
        assertNull(assertIs<ChannelFormResult.Valid>(ChannelForm.parse(ChannelKind.NONE)).config)
    }

    @Test
    fun aWebhookIsTrimmedBeforeItIsChecked() {
        val valid = assertIs<ChannelFormResult.Valid>(
            ChannelForm.parse(ChannelKind.WEBHOOK, url = "  https://example.test/hook \n"),
        )

        assertEquals("https://example.test/hook", (valid.config as HttpEscalationConfig.Webhook).url)
    }

    @Test
    fun aPlainHttpWebhookIsRefusedWithAReasonRatherThanAnException() {
        // The whole point: from Swift, a thrown Kotlin exception is a crash, not an error.
        val invalid = assertIs<ChannelFormResult.Invalid>(
            ChannelForm.parse(ChannelKind.WEBHOOK, url = "http://example.test/hook"),
        )

        assertEquals("A webhook URL must be https", invalid.reason)
    }

    @Test
    fun twilioNeedsEveryField() {
        assertIs<ChannelFormResult.Invalid>(
            ChannelForm.parse(ChannelKind.TWILIO, accountSid = "AC1", authToken = " ", fromNumber = "+1"),
        )
        assertIs<ChannelFormResult.Valid>(
            ChannelForm.parse(ChannelKind.TWILIO, accountSid = "AC1", authToken = "t", fromNumber = "+1"),
        )
    }
}
