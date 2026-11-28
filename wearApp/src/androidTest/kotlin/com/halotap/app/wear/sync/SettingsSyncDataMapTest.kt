package com.halotap.app.wear.sync

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import com.halotap.app.DisarmSecret
import com.halotap.app.escalation.EmergencyContact
import com.halotap.app.escalation.HttpEscalationConfig
import com.halotap.app.settings.KeystoreSettingsStore
import com.halotap.app.settings.HalotapSettings
import com.halotap.app.settings.SettingsSync
import io.github.chornge.kmpeer.toDataMap
import io.github.chornge.kmpeer.toPayload
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The sync payload through a real Wearable `DataMap`, not a hand-made map: the container can
 * change value types in ways a plain map would not.
 */
class SettingsSyncDataMapTest {

    private val context: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    private val preferencesName = "halotap.settings.synctest"

    private fun store() = KeystoreSettingsStore(context, preferencesName)

    @BeforeTest
    @AfterTest
    fun clearPreferences() {
        context.getSharedPreferences(preferencesName, Context.MODE_PRIVATE).edit().clear().commit()
    }

    private fun publish(settings: HalotapSettings, stamp: Long = 1L): Map<String, Any?> =
        SettingsSync.encode(settings, stamp).toDataMap().toPayload()

    @Test
    fun contactsSurviveTheDataMap() {
        val phone = HalotapSettings(
            contacts = listOf(
                EmergencyContact("Ada", "+15550001"),
                EmergencyContact("Grace", "+15550002"),
            ),
        )

        assertTrue(SettingsSync.apply(publish(phone), store()))

        val watch = store().load()
        assertEquals(listOf("Ada", "Grace"), watch.contacts.map { it.name })
        assertEquals("+15550002", watch.contacts[1].phoneNumber)
    }

    @Test
    fun aWatchThatReceivesContactsCanEscalate() {
        assertFalse(store().load().canEscalate)

        SettingsSync.apply(
            publish(HalotapSettings(contacts = listOf(EmergencyContact("Ada", "+15550001")))),
            store(),
        )

        assertTrue(store().load().canEscalate)
    }

    @Test
    fun theEndpointSurvivesTheDataMap() {
        val phone = HalotapSettings(
            http = HttpEscalationConfig.Twilio("AC123", "token", "+15559999"),
        )

        SettingsSync.apply(publish(phone), store())

        assertEquals(
            "AC123",
            (store().load().http as HttpEscalationConfig.Twilio).accountSid,
        )
    }

    @Test
    fun aDuressCodeOnTheWatchSurvivesARealDataMapRoundTrip() {
        store().saveDuressSecret(DisarmSecret.ofPin("5150"))

        SettingsSync.apply(
            publish(
                HalotapSettings(
                    contacts = listOf(EmergencyContact("Ada", "+15550001")),
                ),
            ),
            store(),
        )

        assertTrue(store().load().duressSecret!!.matches("5150"))
    }

    @Test
    fun theWatchesOwnPinIsNotOverwritten() {
        store().saveSecret(DisarmSecret.ofPin("4821"))

        SettingsSync.apply(publish(HalotapSettings(secret = DisarmSecret.ofPin("1111"))), store())

        assertTrue(store().load().secret!!.matches("4821"))
    }

    @Test
    fun clearingContactsOnThePhoneClearsThemOnTheWatch() {
        SettingsSync.apply(
            publish(HalotapSettings(contacts = listOf(EmergencyContact("Ada", "+1")))),
            store(),
        )
        assertTrue(store().load().canEscalate)

        SettingsSync.apply(publish(HalotapSettings(), stamp = 2L), store())
        assertFalse(store().load().canEscalate)
    }

    @Test
    fun syncedContactsAreStillEncryptedAtRest() {
        SettingsSync.apply(
            publish(HalotapSettings(contacts = listOf(EmergencyContact("Ada Lovelace", "+15550001")))),
            store(),
        )

        val raw = context.getSharedPreferences(preferencesName, Context.MODE_PRIVATE)
            .all.values.joinToString(" ") { it.toString() }
        assertFalse(raw.contains("Ada Lovelace"))
        assertFalse(raw.contains("+15550001"))
    }
}
