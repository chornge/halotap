package com.halotap.app.settings

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import com.halotap.app.DisarmSecret
import com.halotap.app.escalation.EmergencyContact
import com.halotap.app.escalation.HttpEscalationConfig
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield

class KeystoreSettingsStoreTest {

    private val context: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    private val preferencesName = "halotap.settings.test"

    private fun store() = KeystoreSettingsStore(context, preferencesName)

    @BeforeTest
    @AfterTest
    fun clearPreferences() {
        context.getSharedPreferences(preferencesName, Context.MODE_PRIVATE)
            .edit().clear().commit()
    }

    @Test
    fun aFreshStoreIsUnconfigured() {
        val settings = store().load()
        assertNull(settings.secret)
        assertFalse(settings.isConfigured)
        assertTrue(settings.contacts.isEmpty())
    }

    @Test
    fun theSecretRoundTrips() {
        store().saveSecret(DisarmSecret.ofPin("4821"))

        val loaded = store().load().secret
        assertTrue(loaded!!.matches("4821"))
        assertFalse(loaded.matches("1234"))
    }

    @Test
    fun theSecretIsNotStoredInPlaintext() {
        store().saveSecret(DisarmSecret.ofPin("4821"))

        val raw = context.getSharedPreferences(preferencesName, Context.MODE_PRIVATE)
            .getString("secret", null)
        assertTrue(raw != null && raw.isNotBlank())
        assertFalse(raw.contains("4821"))
    }

    @Test
    fun theSameValueEncryptsDifferentlyEachTime() {
        // Identical ciphertext for identical input would mean a reused GCM IV.
        val preferences = context.getSharedPreferences(preferencesName, Context.MODE_PRIVATE)

        store().saveSecret(DisarmSecret.ofPin("4821"))
        val first = preferences.getString("secret", null)
        store().saveSecret(DisarmSecret.ofPin("4821"))
        val second = preferences.getString("secret", null)

        assertFalse(first == second)
    }

    @Test
    fun theDuressCodeIsStoredSeparatelyFromTheSecret() {
        val store = store()
        store.saveSecret(DisarmSecret.ofPin("4821"))
        store.saveDuressSecret(DisarmSecret.ofPin("9876"))

        val loaded = store().load()
        assertTrue(loaded.secret!!.matches("4821"))
        assertTrue(loaded.duressSecret!!.matches("9876"))
        assertFalse(loaded.duressSecret!!.matches("4821"))
    }

    @Test
    fun contactsRoundTripInOrder() {
        store().saveContacts(
            listOf(
                EmergencyContact("Ada", "+15550001"),
                EmergencyContact("Grace", "+15550002"),
            ),
        )

        val loaded = store().load().contacts
        assertEquals(listOf("Ada", "Grace"), loaded.map { it.name })
        assertEquals("+15550002", loaded[1].phoneNumber)
    }

    @Test
    fun aSaveThroughAnotherInstanceIsReported() = runBlocking {
        val change = async(start = CoroutineStart.UNDISPATCHED) { store().changes.first() }
        yield()

        store().saveAlertMessage("Call me")

        withTimeout(5_000) { change.await() }
    }

    @Test
    fun aShorterContactListDoesNotLeaveTheTailBehind() {
        val store = store()
        store.saveContacts(listOf(EmergencyContact("Ada", "+1"), EmergencyContact("Grace", "+2")))
        store.saveContacts(listOf(EmergencyContact("Ada", "+1")))

        assertEquals(listOf("Ada"), store().load().contacts.map { it.name })
    }

    @Test
    fun aSaveIsOnDiskWhenItReturns() {
        store().saveContacts(listOf(EmergencyContact("Ada", "+1")))

        val onDisk = File(context.dataDir, "shared_prefs/$preferencesName.xml").readText()
        assertTrue("contact.count" in onDisk && "contact.0.phone" in onDisk)
    }

    @Test
    fun contactDetailsAreNotStoredInPlaintext() {
        store().saveContacts(listOf(EmergencyContact("Ada Lovelace", "+15550001")))

        val all = context.getSharedPreferences(preferencesName, Context.MODE_PRIVATE)
            .all.values.joinToString(" ") { it.toString() }
        assertFalse(all.contains("Ada Lovelace"))
        assertFalse(all.contains("+15550001"))
    }

    @Test
    fun twilioCredentialsRoundTrip() {
        store().saveHttpConfig(HttpEscalationConfig.Twilio("AC123", "secret-token", "+15559999"))

        val loaded = store().load().http as HttpEscalationConfig.Twilio
        assertEquals("AC123", loaded.accountSid)
        assertEquals("secret-token", loaded.authToken)
    }

    @Test
    fun theAuthTokenIsNotStoredInPlaintext() {
        store().saveHttpConfig(HttpEscalationConfig.Twilio("AC123", "secret-token", "+1"))

        val all = context.getSharedPreferences(preferencesName, Context.MODE_PRIVATE)
            .all.values.joinToString(" ") { it.toString() }
        assertFalse(all.contains("secret-token"))
    }

    @Test
    fun switchingEndpointKindDoesNotLeaveTheOldOneBehind() {
        val store = store()
        store.saveHttpConfig(HttpEscalationConfig.Twilio("AC123", "token", "+1"))
        store.saveHttpConfig(HttpEscalationConfig.Webhook("https://example.test/hook"))

        val loaded = store().load().http
        assertTrue(loaded is HttpEscalationConfig.Webhook)
    }

    @Test
    fun clearingTheSecretReturnsTheAppToSetup() {
        val store = store()
        store.saveSecret(DisarmSecret.ofPin("4821"))
        store.saveSecret(null)

        assertFalse(store().load().isConfigured)
    }

    @Test
    fun unreadableCiphertextIsTreatedAsAbsentRatherThanCrashing() {
        // What a restored backup or a cleared Keystore looks like.
        context.getSharedPreferences(preferencesName, Context.MODE_PRIVATE)
            .edit().putString("secret", "not-base64-at-all!!").commit()

        assertNull(store().load().secret)
    }

    @Test
    fun aCiphertextMovedToAnotherKeyIsRefused() {
        store().saveSecret(DisarmSecret.ofPin("1111"))
        store().saveDuressSecret(DisarmSecret.ofPin("2222"))

        val preferences = context.getSharedPreferences(preferencesName, Context.MODE_PRIVATE)
        val duressCiphertext = assertNotNull(preferences.getString("duress", null))
        preferences.edit().putString("secret", duressCiphertext).commit()

        assertNull(
            store().load().secret,
            "a ciphertext moved from another key must not be readable here",
        )
    }

    @Test
    fun contactsCannotBeReorderedByMovingCiphertext() {
        store().saveContacts(
            listOf(
                EmergencyContact(name = "Ada", phoneNumber = "+15550001"),
                EmergencyContact(name = "Grace", phoneNumber = "+15550002"),
            ),
        )

        val preferences = context.getSharedPreferences(preferencesName, Context.MODE_PRIVATE)
        val second = assertNotNull(preferences.getString("contact.1.phone", null))
        preferences.edit().putString("contact.0.phone", second).commit()

        // The tampered row cannot be decoded, so that contact is dropped.
        assertEquals(1, store().load().contacts.size)
    }

    @Test
    fun aCorruptedValueReadsAsAbsentRatherThanCrashing() {
        store().saveSecret(DisarmSecret.ofPin("4821"))

        val preferences = context.getSharedPreferences(preferencesName, Context.MODE_PRIVATE)
        preferences.edit().putString("secret", "k1:not-base64-at-all").commit()

        assertNull(store().load().secret)
    }

    @Test
    fun aValueTooShortToBeCiphertextIsRefused() {
        val preferences = context.getSharedPreferences(preferencesName, Context.MODE_PRIVATE)
        preferences.edit().putString("secret", "k1:AAAA").commit()

        assertNull(store().load().secret)
    }
}
