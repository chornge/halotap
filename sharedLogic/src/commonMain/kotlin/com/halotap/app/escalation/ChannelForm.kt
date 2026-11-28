package com.halotap.app.escalation

/** Which bring-your-own channel a user chose on a phone's setup screen. */
enum class ChannelKind { NONE, WEBHOOK, TWILIO }

/** What a phone's channel form turns into: a config to save, or why it cannot be saved. */
sealed interface ChannelFormResult {
    /** [config] is null for [ChannelKind.NONE], which clears the channel. */
    data class Valid(val config: HttpEscalationConfig?) : ChannelFormResult
    data class Invalid(val reason: String) : ChannelFormResult
}

/**
 * The one set of rules for what a user may save as their alert channel, shared by both phones.
 *
 * The rules themselves live in [HttpEscalationConfig]'s constructors, which throw. That is
 * right for Kotlin and fatal from Swift: an exception from a Kotlin constructor cannot be
 * caught there and crashes the app. So both phones go through this instead, and get a result
 * they can show rather than an exception one of them cannot catch.
 */
object ChannelForm {

    /** Trims what was typed, as both phones always have, then applies the config's own rules. */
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
