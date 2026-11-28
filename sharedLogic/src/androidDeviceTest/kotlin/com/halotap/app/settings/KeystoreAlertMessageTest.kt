package com.halotap.app.settings

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class KeystoreAlertMessageTest {

    private val context: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    /** Its own file, so the other store tests cannot interfere. */
    private val preferencesName = "halotap.settings.alertmessagetest"

    private fun store() = KeystoreSettingsStore(context, preferencesName)

    @BeforeTest
    @AfterTest
    fun clearPreferences() {
        context.getSharedPreferences(preferencesName, Context.MODE_PRIVATE)
            .edit().clear().commit()
    }

    @Test
    fun theAlertMessageRoundTripsAndClears() {
        store().saveAlertMessage("This is Dana. Call me before anyone else.")
        assertEquals("This is Dana. Call me before anyone else.", store().load().alertMessage)

        store().saveAlertMessage(null)
        assertNull(store().load().alertMessage)
    }

    @Test
    fun theAlertMessageIsNotStoredInPlaintext() {
        store().saveAlertMessage("Call Dana at the station")

        val raw = context.getSharedPreferences(preferencesName, Context.MODE_PRIVATE)
            .getString("alert.message", null)
        assertTrue(raw != null && raw.isNotBlank())
        assertFalse(raw.contains("Dana"))
    }
}
