package com.halotap.app.escalation

object BreachReach {

    data class Line(val text: String, val warning: Boolean = false)

    fun wearOs(
        contactCount: Int,
        watchTexts: Boolean,
        phoneTexts: Boolean?,
        channel: HttpEscalationConfig?,
    ): List<Line> {
        val lines = mutableListOf<Line>()
        val who = if (contactCount == 1) "1 contact" else "$contactCount contacts"

        lines += when {
            contactCount == 0 ->
                Line("No one is texted: add contacts in the Halotap phone app.", warning = true)
            watchTexts -> Line("Texts $who from this watch.")
            phoneTexts == true -> Line("Texts $who through your phone, when it is in reach or online.")
            phoneTexts == false -> Line(
                "This watch cannot text, and your phone is not allowed to. " +
                    "Allow it in the Halotap phone app.",
                warning = true,
            )
            else -> Line(
                "This watch cannot text. Open the Halotap phone app to let your phone text for it.",
                warning = true,
            )
        }

        when (channel) {
            is HttpEscalationConfig.Webhook -> lines += Line(
                if (contactCount == 0) "Posts to your webhook." else "Also posts to your webhook.",
            )
            // Twilio texts the same contacts, so with none it reaches no one either.
            is HttpEscalationConfig.Twilio ->
                if (contactCount > 0) lines += Line("Also texts them through your Twilio number.")
            null -> Unit
        }
        return lines
    }
}
