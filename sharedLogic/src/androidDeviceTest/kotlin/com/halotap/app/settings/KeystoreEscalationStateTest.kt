package com.halotap.app.settings

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import com.halotap.app.escalation.EscalationAttempt
import com.halotap.app.escalation.EscalationOutcome
import com.halotap.app.escalation.EscalationProgress
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** What a breach needs from the store besides the settings: the progress of its retries. */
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
