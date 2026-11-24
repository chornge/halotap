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

/**
 * The user's own alert wording, where it is actually kept.
 *
 * Its own class rather than two more cases on [KeystoreSettingsStoreTest], which the repo
 * already splits by concern elsewhere. On a device because the Android Keystore does not exist
 * on the JVM, and because encryption at rest is half of what is worth proving here.
 */
class KeystoreAlertMessageTest {

    private val context: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    /** Its own file, so this cannot disturb or be disturbed by the other store tests. */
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

        // Null is a real value here: it means "go back to the built-in wording", and a user
        // who asks for that must not find their old message still on the watch.
        store().saveAlertMessage(null)
        assertNull(store().load().alertMessage)
    }

    @Test
    fun theAlertMessageIsNotStoredInPlaintext() {
        // Not a secret, but it is free text the user wrote and it names the people and places
        // that matter to them. Anything readable in this file is readable by anything that
        // gets at the file.
        store().saveAlertMessage("Call Dana at the station")

        val raw = context.getSharedPreferences(preferencesName, Context.MODE_PRIVATE)
            .getString("alert.message", null)
        assertTrue(raw != null && raw.isNotBlank())
        assertFalse(raw.contains("Dana"))
    }
}
