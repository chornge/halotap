package com.halotap.app.settings

import com.halotap.app.escalation.EmergencyContact
import com.halotap.app.escalation.HttpEscalationConfig
import io.github.chornge.kmpeer.Portable
import io.github.chornge.kmpeer.contextWith
import io.github.chornge.kmpeer.fromPropertyList
import io.github.chornge.kmpeer.toPropertyList
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCObjectVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import platform.Foundation.NSError
import platform.Foundation.NSPropertyListBinaryFormat_v1_0
import platform.Foundation.NSPropertyListImmutable
import platform.Foundation.NSPropertyListSerialization
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Halotap's real payloads through what WatchConnectivity actually carries: kmpeer's property
 * list, serialised in binary and read back, then applied on the watch.
 *
 * `SettingsSyncTest` proves the rules; this proves they survive the wire. It is the test that
 * would have caught both an `as? Int` version read and a Kotlin-bridged dictionary that
 * serialises to bytes nothing can read back.
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
class SettingsOverTheWireTest {

    private fun overTheWire(payload: Map<String, Any?>): Map<String, Any?> = memScoped {
        val none = emptyMap<Any?, Any?>()
        val context = Portable.contextWith(none, SettingsSync.PATH, Portable.toPropertyList(payload))
        val error = alloc<ObjCObjectVar<NSError?>>()
        val data = NSPropertyListSerialization.dataWithPropertyList(
            context,
            NSPropertyListBinaryFormat_v1_0,
            0u,
            error.ptr,
        )
        assertNotNull(data, error.value?.localizedDescription)
        val back = NSPropertyListSerialization.propertyListWithData(
            data,
            NSPropertyListImmutable,
            null,
            error.ptr,
        )
        assertNotNull(back, error.value?.localizedDescription)
        @Suppress("UNCHECKED_CAST")
        Portable.fromPropertyList((back as Map<*, *>)[SettingsSync.PATH] as Map<Any?, *>)
    }

    @Test
    fun theIphonesChannelReachesTheWatchAndTouchesNothingElse() {
        val watch = InMemorySettingsStore()
        watch.saveContacts(listOf(EmergencyContact("Ada", "+15550001")))
        watch.saveAlertMessage("my own words")

        val arrived = overTheWire(
            SettingsSync.encodeChannel(
                HttpEscalationConfig.Twilio("AC123", "token", "+15559999"),
                stampMillis = 1_795_806_364_264L,
            ),
        )

        assertTrue(SettingsSync.apply(arrived, watch), "the watch refused a payload that crossed the wire")
        val loaded = watch.load()
        assertEquals("AC123", (loaded.http as HttpEscalationConfig.Twilio).accountSid)
        assertEquals(listOf("Ada"), loaded.contacts.map { it.name })
        assertEquals("my own words", loaded.alertMessage)
    }

    @Test
    fun aFullPayloadSurvivesTheWireToo() {
        // What a Wear-style sender would put on the same wire: contacts as string arrays, an
        // empty message, a webhook.
        val phone = HalotapSettings(
            contacts = listOf(EmergencyContact("Ada", "+15550001"), EmergencyContact("Grace", "+15550002")),
            http = HttpEscalationConfig.Webhook("https://example.test/hook"),
        )
        val watch = InMemorySettingsStore()

        assertTrue(SettingsSync.apply(overTheWire(SettingsSync.encode(phone, 1L)), watch))
        assertEquals(listOf("Ada", "Grace"), watch.load().contacts.map { it.name })
    }
}
