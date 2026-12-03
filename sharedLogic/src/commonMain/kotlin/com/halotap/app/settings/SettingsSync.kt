package com.halotap.app.settings

import com.halotap.app.escalation.BreachMessages
import com.halotap.app.escalation.EmergencyContact
import com.halotap.app.escalation.HttpEscalationConfig

/**
 * What the phone sends to the watch, and how the watch applies it.
 *
 * Each section has exactly one writer: on Wear OS the phone owns contacts, endpoint and message;
 * an iPhone owns only an Apple Watch's endpoint ([encodeChannel]). [apply] leaves an absent
 * contact list or message alone rather than reading absence as "cleared".
 *
 * The PIN and duress code never travel: they are set and checked only on the watch.
 *
 * A flat map of the values kmpeer carries, so no serialization library is needed.
 */
object SettingsSync {

    const val PATH: String = "/halotap/settings"

    const val KEY_CONTACT_NAMES: String = "contactNames"
    const val KEY_CONTACT_PHONES: String = "contactPhones"
    const val KEY_HTTP_KIND: String = "httpKind"
    const val KEY_HTTP_URL: String = "httpUrl"
    const val KEY_HTTP_SID: String = "httpSid"
    const val KEY_HTTP_TOKEN: String = "httpToken"
    const val KEY_HTTP_FROM: String = "httpFrom"

    /**
     * Sent as an empty string when unset, never null: kmpeer drops nulls, and an absent key means
     * the sender does not own the message.
     */
    const val KEY_ALERT_MESSAGE: String = "alertMessage"

    /** Bumped whenever the payload shape changes, so an old watch can refuse a new phone. */
    const val KEY_VERSION: String = "version"

    /** Version 1 watches read an absent duress key as "cleared", so they must refuse this payload. */
    const val VERSION: Int = 2

    /**
     * Increases with every send: the Data Layer redelivers the current item on reconnect, and
     * `putDataItem` discards an unchanged item, which a removal-only change would otherwise be.
     */
    const val KEY_STAMP: String = "stamp"

    const val APPLIED_PATH: String = "/halotap/applied"

    fun stampOf(values: Map<String, Any?>): Long? = (values[KEY_STAMP] as? Number)?.toLong()

    /**
     * The most recently sent of [payloads], for catching up on launch. On Wear OS the watch holds
     * one payload per phone that has published settings to it, in no set order, and a payload
     * from a phone the watch was paired with earlier must not win over the current phone's.
     */
    fun newest(payloads: List<Map<String, Any?>>): Map<String, Any?>? =
        payloads.maxByOrNull { stampOf(it) ?: Long.MIN_VALUE }

    fun encodeApplied(stampMillis: Long): Map<String, Any?> =
        mapOf(KEY_VERSION to VERSION, KEY_STAMP to stampMillis)

    fun appliedStamp(values: Map<String, Any?>): Long? {
        val version = (values[KEY_VERSION] as? Number)?.toInt() ?: return null
        if (version > VERSION) return null
        return stampOf(values)
    }

    /** Everything a Wear OS phone owns: contacts, endpoint and message. */
    fun encode(settings: HalotapSettings, stampMillis: Long): Map<String, Any?> =
        encodeChannel(settings.http, stampMillis) + mapOf(
            KEY_CONTACT_NAMES to settings.contacts.map { it.name }.toTypedArray(),
            KEY_CONTACT_PHONES to settings.contacts.map { it.phoneNumber }.toTypedArray(),
            KEY_ALERT_MESSAGE to settings.alertMessage.orEmpty(),
        )

    /**
     * Only the endpoint, for an Apple Watch that owns its contacts and message: no contact or
     * message keys, so [apply] leaves both alone. A null [http] still clears the watch's endpoint.
     */
    fun encodeChannel(http: HttpEscalationConfig?, stampMillis: Long): Map<String, Any?> = mapOf(
        KEY_VERSION to VERSION,
        KEY_STAMP to stampMillis,
        // Never add the PIN or duress code: they do not leave the watch.
        KEY_HTTP_KIND to http.kind(),
        KEY_HTTP_URL to (http as? HttpEscalationConfig.Webhook)?.url,
        KEY_HTTP_SID to (http as? HttpEscalationConfig.Twilio)?.accountSid,
        KEY_HTTP_TOKEN to (http as? HttpEscalationConfig.Twilio)?.authToken,
        KEY_HTTP_FROM to (http as? HttpEscalationConfig.Twilio)?.fromNumber,
    )

    /**
     * Applies a received payload to [store].
     *
     * Returns false and writes nothing for a newer version or contact names and numbers that do
     * not line up: a half-applied contact list could text the wrong number.
     */
    fun apply(values: Map<String, Any?>, store: SettingsStore): Boolean {
        // Number, not Int: kmpeer delivers every integer as a Long.
        val version = (values[KEY_VERSION] as? Number)?.toInt() ?: return false
        if (version > VERSION) return false

        val ownsContacts = KEY_CONTACT_NAMES in values || KEY_CONTACT_PHONES in values
        val contacts = if (ownsContacts) values.decodeContacts() ?: return false else null

        contacts?.let(store::saveContacts)
        store.saveHttpConfig(values.decodeHttp())
        if (values.containsKey(KEY_ALERT_MESSAGE)) {
            store.saveAlertMessage(BreachMessages.sanitize(values[KEY_ALERT_MESSAGE] as? String))
        }
        // Never apply a secret: an older phone's payload may still carry a duress code.
        return true
    }

    /** Null when the two arrays disagree or only one is present; the whole payload is then rejected. */
    private fun Map<String, Any?>.decodeContacts(): List<EmergencyContact>? {
        val names = this[KEY_CONTACT_NAMES].asStrings() ?: return null
        val phones = this[KEY_CONTACT_PHONES].asStrings() ?: return null
        if (names.size != phones.size) return null

        return names.zip(phones)
            // Blank rows would throw in EmergencyContact; drop them rather than reject the payload.
            .filter { (name, phone) -> name.isNotBlank() && phone.isNotBlank() }
            .map { (name, phone) -> EmergencyContact(name = name, phoneNumber = phone) }
    }

    private fun HttpEscalationConfig?.kind(): String? = when (this) {
        null -> null
        is HttpEscalationConfig.Webhook -> "webhook"
        is HttpEscalationConfig.Twilio -> "twilio"
    }

    private fun Map<String, Any?>.decodeHttp(): HttpEscalationConfig? =
        when (this[KEY_HTTP_KIND] as? String) {
            "webhook" -> (this[KEY_HTTP_URL] as? String)
                ?.takeIf { it.startsWith("https://") }
                ?.let(HttpEscalationConfig::Webhook)

            "twilio" -> {
                val sid = this[KEY_HTTP_SID] as? String
                val token = this[KEY_HTTP_TOKEN] as? String
                val from = this[KEY_HTTP_FROM] as? String
                if (!sid.isNullOrBlank() && !token.isNullOrBlank() && !from.isNullOrBlank()) {
                    HttpEscalationConfig.Twilio(sid, token, from)
                } else {
                    null
                }
            }

            else -> null
        }
}

private fun Any?.asStrings(): List<String>? = when (this) {
    is Array<*> -> mapNotNull { it as? String }
    is List<*> -> mapNotNull { it as? String }
    else -> null
}
