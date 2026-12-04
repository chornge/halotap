package com.halotap.app.escalation

/** The phone texts its own contact list, so no phone number travels back from the watch. */
object PhoneRelay {

    const val BREACH_PATH: String = "/halotap/breach"

    const val CAPABILITY_PATH: String = "/halotap/phone"

    const val RESULT_PATH: String = "/halotap/breach-result"

    const val VERSION: Int = 1

    const val LATE_AFTER_MILLIS: Long = 2 * 60 * 1000

    private const val KEY_VERSION = "version"
    private const val KEY_TOKEN = "token"
    private const val KEY_OCCURRED_AT = "occurredAt"
    private const val KEY_MESSAGE = "message"
    private const val KEY_TEXTS = "texts"
    private const val KEY_OUTCOME = "outcome"
    private const val KEY_RECALLED = "recalled"

    fun encodeBreach(breach: RelayedBreach): Map<String, Any?> = mapOf(
        KEY_VERSION to VERSION,
        KEY_TOKEN to breach.token,
        KEY_OCCURRED_AT to breach.occurredAtMillis,
        KEY_MESSAGE to breach.message,
    )

    fun decodeBreach(payload: Map<String, Any?>): RelayedBreach? {
        if (!readable(payload)) return null
        // Number, not Long: a transport may hand an Int back as a Long, or the reverse.
        val token = (payload[KEY_TOKEN] as? Number)?.toLong() ?: return null
        val occurredAt = (payload[KEY_OCCURRED_AT] as? Number)?.toLong() ?: return null
        val message = (payload[KEY_MESSAGE] as? String)?.takeIf { it.isNotBlank() } ?: return null
        return RelayedBreach(token = token, occurredAtMillis = occurredAt, message = message)
    }

    /**
     * Sent on [BREACH_PATH] in place of the breach it recalls, so a phone that has not received
     * the breach yet never does. It has no message, so a phone that predates recalls refuses it
     * rather than texting it.
     */
    fun encodeRecall(recall: RelayRecall): Map<String, Any?> = mapOf(
        KEY_VERSION to VERSION,
        KEY_TOKEN to recall.token,
        KEY_OCCURRED_AT to recall.occurredAtMillis,
        KEY_RECALLED to true,
    )

    fun decodeRecall(payload: Map<String, Any?>): RelayRecall? {
        if (!readable(payload) || payload[KEY_RECALLED] != true) return null
        val token = (payload[KEY_TOKEN] as? Number)?.toLong() ?: return null
        val occurredAt = (payload[KEY_OCCURRED_AT] as? Number)?.toLong() ?: return null
        return RelayRecall(token = token, occurredAtMillis = occurredAt)
    }

    // A late alert is still sent: the phone may have been out of reach for the very reason
    // the wearer needed help.
    fun textToSend(breach: RelayedBreach, nowMillis: Long, formatTime: (Long) -> String): String {
        if (nowMillis - breach.occurredAtMillis < LATE_AFTER_MILLIS) return breach.message
        return "${breach.message} (Raised at ${formatTime(breach.occurredAtMillis)}; " +
            "this text was delayed.)"
    }

    fun encodeResult(result: RelayResult): Map<String, Any?> = mapOf(
        KEY_VERSION to VERSION,
        KEY_TOKEN to result.token,
        KEY_OCCURRED_AT to result.occurredAtMillis,
        KEY_OUTCOME to result.outcome.wire,
    )

    fun decodeResult(payload: Map<String, Any?>): RelayResult? {
        if (!readable(payload)) return null
        val token = (payload[KEY_TOKEN] as? Number)?.toLong() ?: return null
        val occurredAt = (payload[KEY_OCCURRED_AT] as? Number)?.toLong() ?: return null
        val outcome = RelayOutcome.entries.firstOrNull { it.wire == payload[KEY_OUTCOME] } ?: return null
        return RelayResult(token = token, occurredAtMillis = occurredAt, outcome = outcome)
    }

    fun encodeCapability(texts: Boolean): Map<String, Any?> =
        mapOf(KEY_VERSION to VERSION, KEY_TEXTS to texts)

    fun decodeCapability(payload: Map<String, Any?>): Boolean? {
        if (!readable(payload)) return null
        return payload[KEY_TEXTS] as? Boolean
    }

    private fun readable(payload: Map<String, Any?>): Boolean {
        val version = (payload[KEY_VERSION] as? Number)?.toInt() ?: return false
        return version <= VERSION
    }
}

data class RelayedBreach(
    val token: Long,
    val occurredAtMillis: Long,
    /** Sent as is: rewording it on the phone could drop the duress warning. */
    val message: String,
)

data class RelayRecall(val token: Long, val occurredAtMillis: Long)

/** What the phone did with a [RelayedBreach], which [token] and [occurredAtMillis] echo back. */
data class RelayResult(val token: Long, val occurredAtMillis: Long, val outcome: RelayOutcome)

enum class RelayOutcome(internal val wire: String) {
    TEXTED("texted"),
    UNCONFIRMED("unconfirmed"),
    FAILED("failed"),
    NO_CONTACTS("no-contacts"),

    /** Some contacts were texted and the rest failed. */
    PARTIAL("partial"),
    RECALLED("recalled"),
    ;

    companion object {
        fun of(outcome: EscalationOutcome): RelayOutcome = when (outcome) {
            is EscalationOutcome.Sent -> TEXTED
            is EscalationOutcome.Unconfirmed -> UNCONFIRMED
            is EscalationOutcome.Failed -> FAILED
            is EscalationOutcome.NotConfigured -> NO_CONTACTS
            is EscalationOutcome.Partial -> PARTIAL
        }
    }
}
