package com.halotap.app.escalation

enum class ChannelKind { NONE, WEBHOOK, TWILIO }

sealed interface ChannelFormResult {
    /** [config] is null for [ChannelKind.NONE], which clears the channel. */
    data class Valid(val config: HttpEscalationConfig?) : ChannelFormResult
    data class Invalid(val reason: String) : ChannelFormResult
}

/**
 * Validates a phone's channel form without throwing: [HttpEscalationConfig]'s constructors throw,
 * and a Kotlin exception cannot be caught from Swift.
 */
object ChannelForm {

    /** Trims each field, then applies the config's own rules. */
    fun parse(
        kind: ChannelKind,
        url: String = "",
        accountSid: String = "",
        authToken: String = "",
        fromNumber: String = "",
    ): ChannelFormResult = try {
        ChannelFormResult.Valid(
            when (kind) {
                ChannelKind.NONE -> null
                ChannelKind.WEBHOOK -> HttpEscalationConfig.Webhook(url.trim())
                ChannelKind.TWILIO ->
                    HttpEscalationConfig.Twilio(accountSid.trim(), authToken.trim(), fromNumber.trim())
            },
        )
    } catch (invalid: IllegalArgumentException) {
        ChannelFormResult.Invalid(invalid.message ?: "That channel cannot be saved")
    }
}
