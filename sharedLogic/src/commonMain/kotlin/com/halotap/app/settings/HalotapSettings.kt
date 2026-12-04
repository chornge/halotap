package com.halotap.app.settings

import com.halotap.app.DisarmSecret
import com.halotap.app.StandbySession
import com.halotap.app.escalation.EmergencyContact
import com.halotap.app.escalation.HttpEscalationConfig

/**
 * Everything the user chose during onboarding. A null [secret] means the app has never been set
 * up; there is deliberately no default PIN.
 */
data class HalotapSettings(
    val secret: DisarmSecret? = null,
    /** Fakes a disarm and alerts instead. */
    val duressSecret: DisarmSecret? = null,
    val contacts: List<EmergencyContact> = emptyList(),
    val http: HttpEscalationConfig? = null,
    /**
     * What the contacts are told, or null for the built-in wording. Never a copy of the default,
     * so changes to it reach everyone who never wrote their own.
     */
    val alertMessage: String? = null,
    val maxAttempts: Int = StandbySession.DEFAULT_MAX_ATTEMPTS,
    val graceMillis: Long = StandbySession.DEFAULT_GRACE_MILLIS,
    /** Something was saved but could not be read back, so a missing field may not be a choice. */
    val unreadable: Boolean = false,
) {
    /** Contacts are optional: arming with no one to call is valid. */
    val isConfigured: Boolean get() = secret != null

    val canEscalate: Boolean get() = contacts.isNotEmpty() || http != null
}

/**
 * Persistence for [HalotapSettings], field by field so each platform uses its own key-value API
 * and no JSON parser is needed.
 */
interface SettingsStore {
    fun load(): HalotapSettings

    /**
     * Pass null to clear the secret, which returns the app to its unconfigured state. False when
     * it could not be stored, so the caller must not tell the user it was.
     */
    fun saveSecret(secret: DisarmSecret?): Boolean

    /** Pass null to remove the duress code. False when it could not be stored. */
    fun saveDuressSecret(secret: DisarmSecret?): Boolean

    fun saveContacts(contacts: List<EmergencyContact>)

    fun saveHttpConfig(config: HttpEscalationConfig?)

    /**
     * Pass null for the built-in wording. Callers pass it through
     * [com.halotap.app.escalation.BreachMessages.sanitize] first.
     */
    fun saveAlertMessage(message: String?)

    /** The last alert this watch sent, or null if it has never sent one. */
    fun loadLastAlert(): AlertRecord?

    /** Write down that an alert went out. There is deliberately no matching clear. */
    fun saveLastAlert(record: AlertRecord)
}

/** For tests and previews; nothing survives a restart. */
class InMemorySettingsStore(
    private var settings: HalotapSettings = HalotapSettings(),
) : SettingsStore {
    override fun load(): HalotapSettings = settings

    override fun saveSecret(secret: DisarmSecret?): Boolean {
        settings = settings.copy(secret = secret)
        return true
    }

    override fun saveDuressSecret(secret: DisarmSecret?): Boolean {
        settings = settings.copy(duressSecret = secret)
        return true
    }

    override fun saveContacts(contacts: List<EmergencyContact>) {
        settings = settings.copy(contacts = contacts)
    }

    override fun saveHttpConfig(config: HttpEscalationConfig?) {
        settings = settings.copy(http = config)
    }

    override fun saveAlertMessage(message: String?) {
        settings = settings.copy(alertMessage = message)
    }

    private var lastAlert: AlertRecord? = null

    override fun loadLastAlert(): AlertRecord? = lastAlert

    override fun saveLastAlert(record: AlertRecord) {
        lastAlert = record
    }
}
