package com.halotap.app.settings

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.halotap.app.DisarmSecret
import com.halotap.app.escalation.EmergencyContact
import com.halotap.app.escalation.EscalationProgress
import com.halotap.app.escalation.EscalationProgressStore
import com.halotap.app.escalation.HttpEscalationConfig
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate

/**
 * Settings held in SharedPreferences, every value encrypted with platform crypto under a
 * non-exportable Android Keystore key.
 *
 * Losing the key (app data cleared, restore to a new device) makes the settings unreadable, which
 * returns the app to unconfigured rather than arming with a PIN the user cannot remember.
 *
 * Each value is bound to its preference key as AES-GCM additional authenticated data, so a
 * ciphertext moved to another key (say `duress` over `secret`) fails its tag and reads as absent.
 */
class KeystoreSettingsStore(
    context: Context,
    preferencesName: String = DEFAULT_PREFERENCES,
) : SettingsStore, EscalationProgressStore {

    private val preferences: SharedPreferences =
        context.applicationContext.getSharedPreferences(preferencesName, Context.MODE_PRIVATE)

    val changes: Flow<Unit> = callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> trySend(Unit) }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        awaitClose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }.conflate()

    override fun load(): HalotapSettings {
        val reader = Reader()
        return HalotapSettings(
            secret = reader.read(KEY_SECRET)?.let(DisarmSecret::ofEncoded),
            duressSecret = reader.read(KEY_DURESS)?.let(DisarmSecret::ofEncoded),
            contacts = loadContacts(reader),
            http = loadHttpConfig(reader),
            alertMessage = reader.read(KEY_ALERT_MESSAGE),
            unreadable = reader.failed,
        )
    }

    override fun loadProgress(token: Long): EscalationProgress {
        if (preferences.getLong(KEY_PROGRESS_TOKEN, 0L) != token) return EscalationProgress()
        return EscalationProgress.decode(Reader().read(KEY_PROGRESS))
    }

    // Committed, not applied: the worker's process may go as soon as it returns a retry.
    override fun saveProgress(token: Long, progress: EscalationProgress) {
        preferences.edit()
            .putLong(KEY_PROGRESS_TOKEN, token)
            .putString(KEY_PROGRESS, encrypt(KEY_PROGRESS, progress.encode()))
            .commit()
    }

    override fun clearProgress() {
        preferences.edit().remove(KEY_PROGRESS_TOKEN).remove(KEY_PROGRESS).commit()
    }

    override fun saveSecret(secret: DisarmSecret?): Boolean =
        preferences.edit().apply { put(KEY_SECRET, secret?.encoded) }.commit()

    override fun saveDuressSecret(secret: DisarmSecret?): Boolean =
        preferences.edit().apply { put(KEY_DURESS, secret?.encoded) }.commit()

    override fun saveContacts(contacts: List<EmergencyContact>) = edit {
        // Rewrite wholesale: a shorter list must not leave the tail of a longer one behind.
        removeAll(PREFIX_CONTACT)
        putInt(KEY_CONTACT_COUNT, contacts.size)
        contacts.forEachIndexed { index, contact ->
            put("$PREFIX_CONTACT$index.name", contact.name)
            put("$PREFIX_CONTACT$index.phone", contact.phoneNumber)
        }
    }

    override fun saveHttpConfig(config: HttpEscalationConfig?) = edit {
        removeAll(PREFIX_HTTP)
        when (config) {
            null -> Unit
            is HttpEscalationConfig.Webhook -> {
                put("${PREFIX_HTTP}kind", KIND_WEBHOOK)
                put("${PREFIX_HTTP}url", config.url)
            }
            is HttpEscalationConfig.Twilio -> {
                put("${PREFIX_HTTP}kind", KIND_TWILIO)
                put("${PREFIX_HTTP}sid", config.accountSid)
                put("${PREFIX_HTTP}token", config.authToken)
                put("${PREFIX_HTTP}from", config.fromNumber)
            }
        }
    }

    override fun saveAlertMessage(message: String?) = edit { put(KEY_ALERT_MESSAGE, message) }

    override fun loadLastAlert(): AlertRecord? = Reader().read(KEY_ALERT)?.let(AlertRecords::decode)

    override fun saveLastAlert(record: AlertRecord) =
        edit { put(KEY_ALERT, AlertRecords.encode(record)) }

    private fun loadContacts(reader: Reader): List<EmergencyContact> {
        val count = preferences.getInt(KEY_CONTACT_COUNT, 0)
        return (0 until count).mapNotNull { index ->
            val name = reader.read("$PREFIX_CONTACT$index.name")
            val phone = reader.read("$PREFIX_CONTACT$index.phone")
            if (name != null && phone != null) EmergencyContact(name, phone) else null
        }
    }

    private fun loadHttpConfig(reader: Reader): HttpEscalationConfig? =
        when (reader.read("${PREFIX_HTTP}kind")) {
            KIND_WEBHOOK -> reader.read("${PREFIX_HTTP}url")?.let(HttpEscalationConfig::Webhook)
            KIND_TWILIO -> {
                val sid = reader.read("${PREFIX_HTTP}sid")
                val token = reader.read("${PREFIX_HTTP}token")
                val from = reader.read("${PREFIX_HTTP}from")
                if (sid != null && token != null && from != null) {
                    HttpEscalationConfig.Twilio(sid, token, from)
                } else {
                    null
                }
            }
            else -> null
        }

    // One commit per save, not apply: the process can be killed as soon as a save returns, and a
    // save cut short would leave a contact count without its contacts.
    private fun edit(changes: SharedPreferences.Editor.() -> Unit) {
        val editor = preferences.edit()
        editor.changes()
        editor.commit()
    }

    private fun SharedPreferences.Editor.put(key: String, value: String?) {
        if (value == null) remove(key) else putString(key, encrypt(key, value))
    }

    private fun SharedPreferences.Editor.removeAll(prefix: String) {
        preferences.all.keys.filter { it.startsWith(prefix) }.forEach { remove(it) }
    }

    /** Reads values for one load, noting whether any stored value failed to decrypt. */
    private inner class Reader {
        var failed = false
            private set

        fun read(key: String): String? {
            val stored = preferences.getString(key, null) ?: return null

            if (stored.startsWith(BOUND_PREFIX)) {
                // A lost Keystore key, or a blob moved here from another preference key, reads as
                // absent rather than crashing.
                return decryptOrNote { decrypt(body = stored.removePrefix(BOUND_PREFIX), aad = key) }
            }

            // An unbound value, as written before 0.2.0: read it, then rewrite it bound.
            val legacy = decryptOrNote { decrypt(body = stored, aad = null) } ?: return null
            edit { put(key, legacy) }
            return legacy
        }

        private fun decryptOrNote(decrypt: () -> String): String? =
            runCatching(decrypt).onFailure { failed = true }.getOrNull()
    }

    private fun encrypt(key: String, value: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        // Binds the value to its preference key; contact keys carry their index, so contacts
        // cannot be reordered either.
        cipher.updateAAD(key.toByteArray(Charsets.UTF_8))
        val ciphertext = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        return BOUND_PREFIX + Base64.encodeToString(cipher.iv + ciphertext, Base64.NO_WRAP)
    }

    private fun decrypt(body: String, aad: String?): String {
        val bytes = Base64.decode(body, Base64.NO_WRAP)
        // Checked so a truncated value fails here rather than inside GCMParameterSpec.
        require(bytes.size > IV_LENGTH_BYTES) { "stored value is too short to be ciphertext" }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(
            Cipher.DECRYPT_MODE,
            secretKey(),
            GCMParameterSpec(TAG_LENGTH_BITS, bytes, 0, IV_LENGTH_BYTES),
        )
        aad?.let { cipher.updateAAD(it.toByteArray(Charsets.UTF_8)) }
        return String(
            cipher.doFinal(bytes, IV_LENGTH_BYTES, bytes.size - IV_LENGTH_BYTES),
            Charsets.UTF_8,
        )
    }

    private fun secretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(PROVIDER).apply { load(null) }
        (keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                // Deliberately not setUserAuthenticationRequired: the watch must read the
                // secret to check it, including while locked on the wrist.
                .build(),
        )
        return generator.generateKey()
    }

    private companion object {
        const val DEFAULT_PREFERENCES = "halotap.settings"
        const val PROVIDER = "AndroidKeyStore"
        const val KEY_ALIAS = "halotap.settings.key"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_LENGTH_BYTES = 12
        const val TAG_LENGTH_BITS = 128

        /**
         * Marks a value bound to its preference key. Base64 never produces a colon, so an
         * unprefixed value is unambiguously an unbound one.
         */
        const val BOUND_PREFIX = "k1:"

        const val KEY_SECRET = "secret"
        const val KEY_DURESS = "duress"
        const val KEY_CONTACT_COUNT = "contact.count"
        const val PREFIX_CONTACT = "contact."
        const val PREFIX_HTTP = "http."
        const val KEY_ALERT = "alert.last"

        const val KEY_ALERT_MESSAGE = "alert.message"
        const val KEY_PROGRESS = "escalation.progress"
        const val KEY_PROGRESS_TOKEN = "escalation.progress.token"
        const val KIND_WEBHOOK = "webhook"
        const val KIND_TWILIO = "twilio"
    }
}
