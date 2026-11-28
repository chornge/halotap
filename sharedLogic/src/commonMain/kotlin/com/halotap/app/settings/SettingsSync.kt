package com.halotap.app.settings

import com.halotap.app.escalation.BreachMessages
import com.halotap.app.escalation.EmergencyContact
import com.halotap.app.escalation.HttpEscalationConfig

/**
 * What the phone sends to the watch, and how the watch applies it.
 *
 * The phone is the source of truth for the things a watch cannot collect: emergency contacts,
 * because neither Wear OS nor watchOS has a contact picker; the alert endpoint, because typing
 * a URL or a Twilio token on a watch is not reasonable; and the alert message, for the same
 * reason -- it is a sentence or two of prose, and Wear OS has no sensible way to enter one.
 * Without this the watch has nobody to alert, which made the whole alarm path moot.
 *
 * Each of those has exactly one writer, which is what keeps them simple. On Wear OS the phone
 * writes all three. Apple Watch can read contacts and take dictation itself, so it keeps
 * owning its contacts and message, and the iPhone sends only the endpoint, via
 * [encodeChannel]. A payload says nothing about a section it does not own: [apply] leaves an
 * absent contact list or message alone rather than reading absence as "cleared".
 *
 * **Neither code travels.** The watch asks for its own PIN on first run and sets its own duress
 * code from its settings screen, and those are the secrets that should not move between
 * devices — they are also the ones a user can always re-set on the watch itself if the phone
 * is lost.
 *
 * The duress code used to travel, on the reasoning that there was nowhere on the watch to set
 * one. That stopped being true when both watches grew a settings screen, and it was the wrong
 * reasoning regardless: the duress code is *checked* on the watch and nowhere else, so the
 * watch is the only device that has any use for it. Syncing it gave one field two writers with
 * no way to order them, and the watch always lost — [apply] rewrote the field from the phone's
 * copy on every push, so a duress code set on the watch was silently deleted the next time the
 * user added a contact on the phone. A safety feature that disappears without saying so is
 * worse than one that was never offered.
 *
 * Kept as a flat map of the values kmpeer carries, so the same payload travels over the
 * Wearable Data Layer and WatchConnectivity without a serialization library, and so this is
 * testable with neither present.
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
     * The user's own alert wording, as an empty string when they have not set one.
     *
     * Empty rather than absent, and absent rather than null, because those are three different
     * things here and only two of them are the same. A null never reaches the wire -- kmpeer
     * drops it, because a property list cannot hold one -- so "the user cleared their message"
     * and "this phone is too
     * old to know about messages" would arrive looking identical -- and treating the second as
     * the first is exactly how the duress code used to get deleted. A new phone always sends
     * the key; an old one never does; [apply] writes the field only when it is present.
     */
    const val KEY_ALERT_MESSAGE: String = "alertMessage"

    /** Bumped whenever the payload shape changes, so an old watch can refuse a new phone. */
    const val KEY_VERSION: String = "version"

    /**
     * 2 since the duress code stopped travelling.
     *
     * Bumped rather than left alone precisely so an old watch *refuses* this payload. An old
     * [apply] reads a missing duress key as "the user cleared it" and would delete the code the
     * watch holds — the very bug this version removes. Refusing means contacts stop updating
     * until the watch is updated too, which is the better of the two failures: stale contacts
     * are visible on the watch's own settings screen, a deleted duress code is not.
     */
    const val VERSION: Int = 2

    /**
     * A monotonically increasing stamp the sender sets.
     *
     * The Data Layer redelivers the current item whenever the devices reconnect, so without
     * this the watch would re-apply the same settings repeatedly. It also makes the payload
     * differ when only a removal happened, which `putDataItem` would otherwise discard as an
     * unchanged item.
     */
    const val KEY_STAMP: String = "stamp"

    /** Everything a Wear OS phone owns: contacts, endpoint and message. */
    fun encode(settings: HalotapSettings, stampMillis: Long): Map<String, Any?> =
        encodeChannel(settings.http, stampMillis) + mapOf(
            KEY_CONTACT_NAMES to settings.contacts.map { it.name }.toTypedArray(),
            KEY_CONTACT_PHONES to settings.contacts.map { it.phoneNumber }.toTypedArray(),
            KEY_ALERT_MESSAGE to settings.alertMessage.orEmpty(),
        )

    /**
     * Only the endpoint: what an iPhone owns for an Apple Watch, which picks its own contacts
     * and dictates its own message. Carries no contact keys and no message key, so [apply]
     * leaves both exactly as the watch has them.
     *
     * A null [http] still clears the watch's endpoint. The sender owns that field, so "none"
     * is a real answer rather than "not mine to say".
     */
    fun encodeChannel(http: HttpEscalationConfig?, stampMillis: Long): Map<String, Any?> = mapOf(
        KEY_VERSION to VERSION,
        KEY_STAMP to stampMillis,
        // No secret of either kind. Neither the PIN nor the duress code belongs on the wire:
        // the watch is the only device that checks them.
        KEY_HTTP_KIND to http.kind(),
        KEY_HTTP_URL to (http as? HttpEscalationConfig.Webhook)?.url,
        KEY_HTTP_SID to (http as? HttpEscalationConfig.Twilio)?.accountSid,
        KEY_HTTP_TOKEN to (http as? HttpEscalationConfig.Twilio)?.authToken,
        KEY_HTTP_FROM to (http as? HttpEscalationConfig.Twilio)?.fromNumber,
    )

    /**
     * Applies a received payload to [store].
     *
     * Returns false and writes nothing when the payload cannot be trusted — a newer version,
     * or contact names and numbers that do not line up. A half-applied contact list is worse
     * than an unchanged one: it would mean texting the wrong number in an emergency.
     */
    fun apply(values: Map<String, Any?>, store: SettingsStore): Boolean {
        // Any integer: kmpeer delivers every integer as a Long, because Apple's wire format
        // cannot tell an Int from a Long, and an `as? Int` here refused every payload.
        val version = (values[KEY_VERSION] as? Number)?.toInt() ?: return false
        if (version > VERSION) return false

        val ownsContacts = KEY_CONTACT_NAMES in values || KEY_CONTACT_PHONES in values
        val contacts = if (ownsContacts) values.decodeContacts() ?: return false else null

        // Absent means "not the sender's to say" -- an iPhone does not own an Apple Watch's
        // contacts -- so the watch's own list is left exactly as it is.
        contacts?.let(store::saveContacts)
        store.saveHttpConfig(values.decodeHttp())
        // Only when the phone actually said something about it. A payload from a phone that
        // predates the custom message carries no key at all, and reading that as "cleared"
        // would quietly throw away wording the user wrote.
        if (values.containsKey(KEY_ALERT_MESSAGE)) {
            store.saveAlertMessage(BreachMessages.sanitize(values[KEY_ALERT_MESSAGE] as? String))
        }
        // Nothing touches the secrets, and nothing may be added here that does. A payload from
        // an older phone still carries a duress code; it is ignored rather than applied, so a
        // watch on this version cannot have its own code overwritten during a staged update.
        return true
    }

    /**
     * Null when the two arrays disagree -- including when only one of them is present -- which
     * must reject the whole payload rather than applying half of it: a mismatched list would
     * mean texting the wrong number.
     */
    private fun Map<String, Any?>.decodeContacts(): List<EmergencyContact>? {
        val names = this[KEY_CONTACT_NAMES].asStrings() ?: return null
        val phones = this[KEY_CONTACT_PHONES].asStrings() ?: return null
        if (names.size != phones.size) return null

        return names.zip(phones)
            // Blank entries cannot make a valid contact and would throw; drop them rather
            // than rejecting the whole payload over one bad row.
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

    private fun Any?.asStrings(): List<String>? = when (this) {
        is Array<*> -> mapNotNull { it as? String }
        is List<*> -> mapNotNull { it as? String }
        else -> null
    }
}
