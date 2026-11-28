package com.halotap.app.escalation

/** The phone texts its own contact list, so no phone number travels back from the watch. */
object PhoneRelay {

    const val BREACH_PATH: String = "/halotap/breach"

    const val CAPABILITY_PATH: String = "/halotap/phone"

    const val VERSION: Int = 1

    const val LATE_AFTER_MILLIS: Long = 2 * 60 * 1000

    private const val KEY_VERSION = "version"
    private const val KEY_TOKEN = "token"
    private const val KEY_OCCURRED_AT = "occurredAt"
    private const val KEY_MESSAGE = "message"
    private const val KEY_TEXTS = "texts"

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

    // A late alert is still sent: the phone may have been out of reach for the very reason
    // the wearer needed help.
    fun textToSend(breach: RelayedBreach, nowMillis: Long, formatTime: (Long) -> String): String {
        if (nowMillis - breach.occurredAtMillis < LATE_AFTER_MILLIS) return breach.message
        return "${breach.message} (Raised at ${formatTime(breach.occurredAtMillis)}; " +
            "this text was delayed.)"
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
