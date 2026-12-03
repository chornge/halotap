package com.halotap.app.settings

import com.halotap.app.DisarmSecret
import com.halotap.app.escalation.EmergencyContact
import com.halotap.app.escalation.HttpEscalationConfig
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SettingsSyncTest {

    private val phoneSettings = HalotapSettings(
        secret = DisarmSecret.ofPin("1234"),
        duressSecret = DisarmSecret.ofPin("9876"),
        contacts = listOf(
            EmergencyContact("Ada", "+15550001"),
            EmergencyContact("Grace", "+15550002"),
        ),
        http = HttpEscalationConfig.Twilio("AC123", "token", "+15559999"),
    )

    private fun roundTrip(settings: HalotapSettings = phoneSettings): HalotapSettings {
        val watch = InMemorySettingsStore()
        assertTrue(SettingsSync.apply(SettingsSync.encode(settings, stampMillis = 1), watch))
        return watch.load()
    }

    @Test
    fun contactsReachTheWatch() {
        val watch = roundTrip()
        assertEquals(listOf("Ada", "Grace"), watch.contacts.map { it.name })
        assertEquals("+15550002", watch.contacts[1].phoneNumber)
        assertTrue(watch.canEscalate)
    }

    @Test
    fun theEndpointReachesTheWatch() {
        val watch = roundTrip()
        assertEquals("AC123", (watch.http as HttpEscalationConfig.Twilio).accountSid)
    }

    @Test
    fun theDisarmPinDoesNotTravel() {
        val watch = InMemorySettingsStore()
        watch.saveSecret(DisarmSecret.ofPin("4821"))
        SettingsSync.apply(SettingsSync.encode(phoneSettings, stampMillis = 1), watch)

        assertTrue(watch.load().secret!!.matches("4821"))
    }

    @Test
    fun aWebhookRoundTrips() {
        val watch = roundTrip(
            phoneSettings.copy(http = HttpEscalationConfig.Webhook("https://example.test/hook")),
        )
        assertEquals("https://example.test/hook", (watch.http as HttpEscalationConfig.Webhook).url)
    }

    @Test
    fun removingEverythingOnThePhoneRemovesWhatThePhoneOwns() {
        val watch = InMemorySettingsStore()
        SettingsSync.apply(SettingsSync.encode(phoneSettings, stampMillis = 1), watch)
        SettingsSync.apply(SettingsSync.encode(HalotapSettings(), stampMillis = 2), watch)

        val loaded = watch.load()
        assertTrue(loaded.contacts.isEmpty())
        assertNull(loaded.http)
    }

    @Test
    fun aNewerPayloadVersionIsRefusedRatherThanGuessedAt() {
        val watch = InMemorySettingsStore()
        val future = SettingsSync.encode(phoneSettings, stampMillis = 1)
            .toMutableMap()
            .apply { put(SettingsSync.KEY_VERSION, SettingsSync.VERSION + 1) }

        assertFalse(SettingsSync.apply(future, watch))
        assertTrue(watch.load().contacts.isEmpty())
    }

    @Test
    fun mismatchedNamesAndNumbersAreRejectedWholesale() {
        val watch = InMemorySettingsStore()
        watch.saveContacts(listOf(EmergencyContact("Ada", "+15550001")))

        val corrupt = SettingsSync.encode(phoneSettings, stampMillis = 1)
            .toMutableMap()
            .apply { put(SettingsSync.KEY_CONTACT_PHONES, arrayOf("+15550001")) }

        assertFalse(SettingsSync.apply(corrupt, watch))
        assertEquals(listOf("Ada"), watch.load().contacts.map { it.name })
    }

    @Test
    fun aBlankContactRowIsDroppedWithoutLosingTheRest() {
        val watch = InMemorySettingsStore()
        val withBlank = SettingsSync.encode(phoneSettings, stampMillis = 1)
            .toMutableMap()
            .apply {
                put(SettingsSync.KEY_CONTACT_NAMES, arrayOf("Ada", "   "))
                put(SettingsSync.KEY_CONTACT_PHONES, arrayOf("+15550001", "+15550002"))
            }

        assertTrue(SettingsSync.apply(withBlank, watch))
        assertEquals(listOf("Ada"), watch.load().contacts.map { it.name })
    }

    @Test
    fun anInsecureWebhookIsRefused() {
        val watch = InMemorySettingsStore()
        val insecure = SettingsSync.encode(phoneSettings, stampMillis = 1)
            .toMutableMap()
            .apply {
                put(SettingsSync.KEY_HTTP_KIND, "webhook")
                put(SettingsSync.KEY_HTTP_URL, "http://insecure.test/hook")
            }

        assertTrue(SettingsSync.apply(insecure, watch))
        assertNull(watch.load().http)
    }

    @Test
    fun theStampChangesSoARemovalIsNotDiscardedAsUnchanged() {
        val first = SettingsSync.encode(HalotapSettings(), stampMillis = 1)
        val second = SettingsSync.encode(HalotapSettings(), stampMillis = 2)
        assertFalse(first[SettingsSync.KEY_STAMP] == second[SettingsSync.KEY_STAMP])
    }

    @Test
    fun aDuressCodeSetOnTheWatchSurvivesEveryPhonePush() {
        val watch = InMemorySettingsStore()
        watch.saveDuressSecret(DisarmSecret.ofPin("5150"))

        val phone = phoneSettings.copy(duressSecret = null)
        assertTrue(SettingsSync.apply(SettingsSync.encode(phone, stampMillis = 1), watch))
        assertTrue(SettingsSync.apply(SettingsSync.encode(phone, stampMillis = 2), watch))

        val kept = assertNotNull(
            watch.load().duressSecret,
            "the watch owns the duress code; a phone push must not be able to clear it",
        )
        assertTrue(kept.matches("5150"))
    }

    @Test
    fun aPhoneThatStillSendsADuressCodeCannotOverwriteTheWatchs() {
        val watch = InMemorySettingsStore()
        watch.saveDuressSecret(DisarmSecret.ofPin("5150"))

        val fromOldPhone = SettingsSync.encode(phoneSettings, stampMillis = 1)
            .toMutableMap()
            .apply { put("duress", DisarmSecret.ofPin("9876").encoded) }

        assertTrue(SettingsSync.apply(fromOldPhone, watch))
        val kept = assertNotNull(watch.load().duressSecret, "the watch's own code must stand")
        assertTrue(kept.matches("5150"), "the phone's code must not have been taken")
    }

    @Test
    fun noSecretOfEitherKindIsPutOnTheWire() {
        val encoded = SettingsSync.encode(phoneSettings, stampMillis = 1)
        val values = encoded.values.filterIsInstance<String>()

        assertFalse(encoded.containsKey("duress"), "the duress code must not travel")
        assertFalse(values.contains("9876"), "the duress code must not travel under any key")
        assertFalse(values.contains("1234"), "the disarm PIN must not travel under any key")
    }

    @Test
    fun theAlertMessageReachesTheWatch() {
        val written = "This is Dana. Call me before anyone else."
        val watch = roundTrip(phoneSettings.copy(alertMessage = written))

        assertEquals(written, watch.alertMessage)
    }

    @Test
    fun clearingTheMessageOnThePhoneClearsItOnTheWatch() {
        val watch = InMemorySettingsStore()
        watch.saveAlertMessage("an older message")

        assertTrue(SettingsSync.apply(SettingsSync.encode(phoneSettings, stampMillis = 2), watch))

        assertNull(watch.load().alertMessage)
    }

    @Test
    fun aPhoneThatPredatesTheAlertMessageLeavesTheWatchsAlone() {
        val watch = InMemorySettingsStore()
        watch.saveAlertMessage("written months ago and still wanted")

        val fromOldPhone = SettingsSync.encode(phoneSettings, stampMillis = 1)
            .toMutableMap()
            .apply { remove(SettingsSync.KEY_ALERT_MESSAGE) }

        assertTrue(SettingsSync.apply(fromOldPhone, watch))

        assertEquals(
            "written months ago and still wanted",
            watch.load().alertMessage,
            "an old phone silently deleted the user's own wording",
        )
    }

    @Test
    fun aMessageArrivesAlreadyTrimmedToWhatWillBeSent() {
        val watch = roundTrip(phoneSettings.copy(alertMessage = "  padded  "))

        assertEquals("padded", watch.alertMessage)
    }

    @Test
    fun aChannelOnlyPayloadSetsTheEndpointAndLeavesEverythingTheWatchOwnsAlone() {
        val watch = InMemorySettingsStore()
        watch.saveContacts(listOf(EmergencyContact("Ada", "+15550001")))
        watch.saveAlertMessage("my own words")

        val fromIphone = SettingsSync.encodeChannel(
            HttpEscalationConfig.Webhook("https://example.test/hook"),
            stampMillis = 1,
        )

        assertTrue(SettingsSync.apply(fromIphone, watch))
        val loaded = watch.load()
        assertEquals("https://example.test/hook", (loaded.http as HttpEscalationConfig.Webhook).url)
        assertEquals(listOf("Ada"), loaded.contacts.map { it.name })
        assertEquals("my own words", loaded.alertMessage)
    }

    @Test
    fun clearingTheChannelOnTheIphoneClearsItOnTheWatch() {
        val watch = InMemorySettingsStore()
        SettingsSync.apply(SettingsSync.encodeChannel(phoneSettings.http, stampMillis = 1), watch)
        assertNotNull(watch.load().http)

        SettingsSync.apply(SettingsSync.encodeChannel(null, stampMillis = 2), watch)

        assertNull(watch.load().http)
    }

    @Test
    fun aChannelOnlyPayloadCarriesNoContactsNoMessageAndNoSecret() {
        val keys = SettingsSync.encodeChannel(phoneSettings.http, stampMillis = 1).keys

        assertFalse(SettingsSync.KEY_CONTACT_NAMES in keys)
        assertFalse(SettingsSync.KEY_CONTACT_PHONES in keys)
        assertFalse(SettingsSync.KEY_ALERT_MESSAGE in keys)
        val secretish = listOf("secret", "duress", "pin")
        assertTrue(keys.none { key -> secretish.any { it in key.lowercase() } })
    }

    @Test
    fun oneContactArrayWithoutTheOtherIsStillRejectedWholesale() {
        val watch = InMemorySettingsStore()
        watch.saveContacts(listOf(EmergencyContact("Ada", "+15550001")))

        val namesOnly = SettingsSync.encode(phoneSettings, stampMillis = 1)
            .toMutableMap()
            .apply { remove(SettingsSync.KEY_CONTACT_PHONES) }

        assertFalse(SettingsSync.apply(namesOnly, watch))
        assertEquals(listOf("Ada"), watch.load().contacts.map { it.name })
    }

    @Test
    fun aVersionThatArrivesAsLongIsAccepted() {
        // kmpeer delivers every integer as a Long.
        val overTheWire = SettingsSync.encode(phoneSettings, stampMillis = 1)
            .toMutableMap()
            .apply { put(SettingsSync.KEY_VERSION, SettingsSync.VERSION.toLong()) }

        assertTrue(SettingsSync.apply(overTheWire, InMemorySettingsStore()))
    }

    @Test
    fun contactsThatArriveAsListsRatherThanArraysAreAccepted() {
        // kmpeer delivers string arrays as lists.
        val overTheWire = SettingsSync.encode(phoneSettings, stampMillis = 1)
            .mapValues { (_, value) -> if (value is Array<*>) value.toList() else value }
        val watch = InMemorySettingsStore()

        assertTrue(SettingsSync.apply(overTheWire, watch))
        assertEquals(listOf("Ada", "Grace"), watch.load().contacts.map { it.name })
    }

    @Test
    fun theWatchConfirmsTheExactPayloadItApplied() {
        val sent = SettingsSync.encodeChannel(http = null, stampMillis = 1_234)

        val stamp = assertNotNull(SettingsSync.stampOf(sent))
        assertEquals(1_234L, SettingsSync.appliedStamp(SettingsSync.encodeApplied(stamp)))
    }

    @Test
    fun aConfirmationIsReadWhicheverWidthTheTransportHandsBack() {
        assertEquals(7L, SettingsSync.appliedStamp(mapOf("version" to 2L, "stamp" to 7)))
    }

    @Test
    fun catchingUpTakesTheNewestPayloadWhateverTheOrder() {
        val earlierPhone = SettingsSync.encode(phoneSettings, stampMillis = 100)
        val currentPhone = SettingsSync.encode(
            phoneSettings.copy(contacts = listOf(EmergencyContact("Grace", "+15550002"))),
            stampMillis = 200,
        )

        assertEquals(currentPhone, SettingsSync.newest(listOf(earlierPhone, currentPhone)))
        assertEquals(currentPhone, SettingsSync.newest(listOf(currentPhone, earlierPhone)))
    }

    @Test
    fun aPayloadWithoutAStampLosesToOneWithIt() {
        val stamped = SettingsSync.encode(phoneSettings, stampMillis = 1)
        val unstamped = stamped - SettingsSync.KEY_STAMP

        assertEquals(stamped, SettingsSync.newest(listOf(unstamped, stamped)))
    }

    @Test
    fun thereIsNothingToCatchUpOnWhenNothingIsHeld() {
        assertNull(SettingsSync.newest(emptyList()))
    }

    @Test
    fun aConfirmationFromANewerWatchIsNotGuessedAt() {
        val newer = SettingsSync.encodeApplied(stampMillis = 5) + ("version" to SettingsSync.VERSION + 1)

        assertNull(SettingsSync.appliedStamp(newer))
    }
}
