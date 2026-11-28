package com.halotap.app.wear.escalation

import android.Manifest
import androidx.test.platform.app.InstrumentationRegistry
import kotlin.test.BeforeTest
import com.halotap.app.BreachReason
import com.halotap.app.escalation.BreachContext
import com.halotap.app.escalation.EmergencyContact
import com.halotap.app.escalation.EscalationOutcome
import com.halotap.app.escalation.SmsEscalationChannel
import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.startCoroutine
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class SmsEscalationChannelTest {

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @BeforeTest
    fun grantSendSms() {
        // SEND_SMS is not auto-granted and a reinstall drops earlier grants; without it the
        // channel stops at its permission check.
        InstrumentationRegistry.getInstrumentation().uiAutomation
            .grantRuntimePermission(context.packageName, Manifest.permission.SEND_SMS)
    }

    private fun breach(vararg contacts: EmergencyContact) = BreachContext(
        reason = BreachReason.DEADLINE_PASSED,
        occurredAtMillis = 0,
        contacts = contacts.toList(),
        message = "Halotap test, please ignore.",
    )

    private fun escalate(channel: SmsEscalationChannel, breach: BreachContext): EscalationOutcome {
        var outcome: EscalationOutcome? = null
        val done = CountDownLatch(1)
        suspend { channel.escalate(breach) }.startCoroutine(
            Continuation(EmptyCoroutineContext) { result ->
                outcome = result.getOrThrow()
                done.countDown()
            },
        )
        assertTrue(done.await(60, TimeUnit.SECONDS), "escalate() never completed")
        return outcome!!
    }

    @Test
    fun noContactsIsNotConfiguredRatherThanAFailure() {
        val channel = SmsEscalationChannel(context)
        assertEquals(EscalationOutcome.NotConfigured, escalate(channel, breach()))
    }

    @Test
    fun aSendWithNoConfirmationIsUnconfirmedNotDelivered() {
        // sendTextMessage never throws on no signal, so a call that returned is not a delivery.
        // A 1 ms window guarantees no radio result arrives in time.
        val channel = SmsEscalationChannel(context, resultTimeoutMillis = 1)
        val outcome = escalate(channel, breach(EmergencyContact("Test", "+15555551234")))

        assertIs<EscalationOutcome.Unconfirmed>(outcome)
        assertTrue(outcome.detail.contains("no confirmation"))
    }

    @Test
    fun aRealSendReportsWhateverTheRadioSaid() {
        // Depends on the device's radio, so only an honest outcome and no throw is asserted.
        val channel = SmsEscalationChannel(context)
        val outcome = escalate(channel, breach(EmergencyContact("Test", "+15555551234")))

        assertTrue(
            outcome is EscalationOutcome.Delivered ||
                outcome is EscalationOutcome.Unconfirmed ||
                outcome is EscalationOutcome.Failed,
            "unexpected outcome: $outcome",
        )
        println("radio reported: $outcome")
    }
}
