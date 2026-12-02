package com.halotap.app.settings

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import com.halotap.app.escalation.EmergencyContact
import com.halotap.app.escalation.EscalationAttempt
import com.halotap.app.escalation.EscalationOutcome
import com.halotap.app.escalation.EscalationProgress
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** What a breach needs from the store besides the settings: whether they read back, and its retries. */
class KeystoreEscalationStateTest {

    private val context: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    private val preferencesName = "halotap.settings.escalationtest"

    private fun store() = KeystoreSettingsStore(context, preferencesName)

    @BeforeTest
    @AfterTest
    fun clearPreferences() {
        context.getSharedPreferences(preferencesName, Context.MODE_PRIVATE)
            .edit().clear().commit()
    }

    @Test
    fun aContactThatCannotBeDecryptedMarksTheSettingsUnreadable() {
        store().saveContacts(listOf(EmergencyContact("Ada", "+15550001")))
        context.getSharedPreferences(preferencesName, Context.MODE_PRIVATE)
            .edit().putString("contact.0.phone", "k1:not-base64-at-all").commit()

        val settings = store().load()

        assertTrue(settings.contacts.isEmpty())
        assertTrue(settings.unreadable)
    }

    @Test
    fun settingsThatWereNeverSavedAreNotUnreadable() {
        assertFalse(store().load().unreadable)
    }

    @Test
    fun escalationProgressRoundTripsForItsOwnBreachOnly() {
        val progress = EscalationProgress().after(
            listOf(EscalationAttempt("sms", EscalationOutcome.Partial(setOf("+15550001"), "x"))),
        )

        store().saveProgress(token = 7_000, progress)

        assertEquals(progress, store().loadProgress(token = 7_000))
        assertEquals(EscalationProgress(), store().loadProgress(token = 8_000))
    }

    @Test
    fun escalationProgressIsNotStoredInPlaintext() {
        store().saveProgress(
            token = 7_000,
            EscalationProgress().after(
                listOf(EscalationAttempt("sms", EscalationOutcome.Partial(setOf("+15550001"), "x"))),
            ),
        )

        val all = context.getSharedPreferences(preferencesName, Context.MODE_PRIVATE).all.values
        assertTrue(all.none { it.toString().contains("5550001") })
    }

    @Test
    fun clearingEscalationProgressForgetsIt() {
        val delivered = listOf(EscalationAttempt("sms", EscalationOutcome.Delivered))
        store().saveProgress(token = 7_000, EscalationProgress().after(delivered))

        store().clearProgress()

        assertEquals(EscalationProgress(), store().loadProgress(token = 7_000))
    }
}
