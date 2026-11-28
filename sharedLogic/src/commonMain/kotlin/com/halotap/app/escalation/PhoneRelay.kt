package com.halotap.app.escalation

/**
 * A Wear OS watch with no radio hands its breach to the phone, which texts the contacts. Most
 * Wear OS watches have no radio of their own, while their phone has one and is usually in reach.
 *
 * Flat maps of primitives, like [com.halotap.app.settings.SettingsSync], so they cross the Data
 * Layer as they are. The phone texts its own contact list, the one the watch's copy came from,
 * so no phone number travels back.
 */
object PhoneRelay {

    /** Watch to phone: a breach to text. */
    const val BREACH_PATH: String = "/halotap/breach"

    /** Phone to watch: whether the phone may text, so the watch can say what a breach will do. */
    const val CAPABILITY_PATH: String = "/halotap/phone"

    const val VERSION: Int = 1

    /** Arriving later than this, the text also says when the alert was raised. */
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

    /** Null for a payload this version cannot read, including one from a newer version. */
    fun decodeBreach(payload: Map<String, Any?>): RelayedBreach? {
        if (!readable(payload)) return null
        // Numbers as Number: a transport may hand back an Int as a Long, or the reverse.
        val token = (payload[KEY_TOKEN] as? Number)?.toLong() ?: return null
        val occurredAt = (payload[KEY_OCCURRED_AT] as? Number)?.toLong() ?: return null
        val message = (payload[KEY_MESSAGE] as? String)?.takeIf { it.isNotBlank() } ?: return null
        return RelayedBreach(token = token, occurredAtMillis = occurredAt, message = message)
    }

    /**
     * What the phone sends: the watch's own wording, plus when the alert was raised if it arrives
     * late. A late alert is still sent, because the wall-clock time is only ever reported: the
     * phone may have been out of reach for exactly the reason the wearer needed help.
     */
    fun textToSend(breach: RelayedBreach, nowMillis: Long, formatTime: (Long) -> String): String {
        if (nowMillis - breach.occurredAtMillis < LATE_AFTER_MILLIS) return breach.message
        return "${breach.message} (Raised at ${formatTime(breach.occurredAtMillis)}; " +
            "this text was delayed.)"
    }

    fun encodeCapability(texts: Boolean): Map<String, Any?> =
        mapOf(KEY_VERSION to VERSION, KEY_TEXTS to texts)

    /** Null when unreadable, which the watch treats the same as never having heard. */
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
    /** The watch's breach token: one breach, however often it is handed over, is texted once. */
    val token: Long,
    /** Wall clock, for reporting only. */
    val occurredAtMillis: Long,
    /** Already worded by [BreachMessages.forBreach], duress warning included. */
    val message: String,
)
