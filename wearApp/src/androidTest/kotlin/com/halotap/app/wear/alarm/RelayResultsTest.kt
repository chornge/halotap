package com.halotap.app.wear.alarm

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import com.halotap.app.BreachReason
import com.halotap.app.escalation.RelayOutcome
import com.halotap.app.escalation.RelayResult
import com.halotap.app.settings.AlertRecord
import com.halotap.app.wear.describe
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class RelayResultsTest {

    private val context: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    private val preferencesName = "halotap.relay-result.test"

    private fun results() = RelayResults(context, preferencesName)

    private val handedOver = "phone=unconfirmed, http=not-configured"

    @BeforeTest
    @AfterTest
    fun clearPreferences() {
        context.getSharedPreferences(preferencesName, Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test
    fun nothingIsReportedOnAFreshInstall() {
        assertNull(results().latest())
    }

    @Test
    fun aReportIsReadableByEveryoneElse() {
        val result = RelayResult(token = 7, occurredAtMillis = 1_000, outcome = RelayOutcome.FAILED)
        results().save(result)

        assertEquals(result, results().latest())
    }

    @Test
    fun aTextedReportReadsAsSent() {
        assertEquals("Handed to your phone to text", handedOver.describe())
        assertEquals(
            "Alert sent",
            PhoneRelayChannel.settle(handedOver, RelayOutcome.TEXTED).describe(),
        )
    }

    @Test
    fun anAlertSavedWhenSentWasCalledDeliveredStillReadsAsSent() {
        assertEquals("Alert sent", "sms=delivered, http=not-configured".describe())
    }

    @Test
    fun aFailedReportSaysNoOneWasReached() {
        assertEquals(
            "Could not reach contacts",
            PhoneRelayChannel.settle(handedOver, RelayOutcome.FAILED).describe(),
        )
    }

    @Test
    fun anUnconfirmedReportNoLongerSaysItIsWaitingOnThePhone() {
        assertEquals(
            "Alert handed off, not confirmed",
            PhoneRelayChannel.settle(handedOver, RelayOutcome.UNCONFIRMED).describe(),
        )
    }

    @Test
    fun aRecalledReportSaysThePhoneNeverTexted() {
        assertEquals(
            "Canceled before your phone texted",
            PhoneRelayChannel.settle(handedOver, RelayOutcome.RECALLED).describe(),
        )
    }

    @Test
    fun aBreachTheWatchTextedItselfIsLeftAlone() {
        val texted = "sms=sent, http=not-configured"

        assertEquals(texted, PhoneRelayChannel.settle(texted, RelayOutcome.FAILED))
    }

    @Test
    fun onlyTheAlertTheReportIsAboutIsSettled() {
        results().save(RelayResult(token = 7, occurredAtMillis = 1_000, outcome = RelayOutcome.TEXTED))
        val reported = AlertRecord(
            occurredAtMillis = 1_000,
            reason = BreachReason.DEADLINE_PASSED,
            detail = handedOver,
        )
        val later = reported.copy(occurredAtMillis = 2_000)

        assertEquals("phone=sent, http=not-configured", results().settle(reported).detail)
        assertEquals(handedOver, results().settle(later).detail)
    }
}
