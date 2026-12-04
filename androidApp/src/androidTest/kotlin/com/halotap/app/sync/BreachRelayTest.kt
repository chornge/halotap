package com.halotap.app.sync

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.halotap.app.escalation.EscalationOutcome
import com.halotap.app.escalation.PhoneRelay
import com.halotap.app.escalation.RelayOutcome
import com.halotap.app.escalation.RelayRecall
import com.halotap.app.escalation.RelayResult
import com.halotap.app.escalation.RelayedBreach
import org.junit.runner.RunWith
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

@RunWith(AndroidJUnit4::class)
class BreachRelayTest {

    private val context: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    private val preferencesName = "halotap.relay.test"

    private val breach = RelayedBreach(token = 42, occurredAtMillis = 1_000, message = "Halotap alert")

    private val recall = RelayRecall(token = 42, occurredAtMillis = 1_000)

    private var texted = 0
    private val published = mutableListOf<RelayResult?>()

    private fun relay(failToPublish: Boolean = false) = BreachRelay(
        context = context,
        sendTexts = { _, _ ->
            texted++
            EscalationOutcome.Sent
        },
        publishResult = { result ->
            published += PhoneRelay.decodeResult(result)
            if (failToPublish) error("the watch is out of reach")
        },
        preferencesName = preferencesName,
    )

    @BeforeTest
    @AfterTest
    fun clearPreferences() {
        context.getSharedPreferences(preferencesName, Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test
    fun aRedeliveredBreachReportsItsResultAgainWithoutTextingTwice() {
        relay(failToPublish = true).text(PhoneRelay.encodeBreach(breach))
        relay().text(PhoneRelay.encodeBreach(breach))

        assertEquals(1, texted)
        val result = RelayResult(breach.token, breach.occurredAtMillis, RelayOutcome.TEXTED)
        assertEquals(listOf<RelayResult?>(result, result), published)
    }

    @Test
    fun aNewBreachIsTexted() {
        relay().text(PhoneRelay.encodeBreach(breach))
        relay().text(PhoneRelay.encodeBreach(breach.copy(token = 43)))

        assertEquals(2, texted)
    }

    @Test
    fun aRecalledBreachIsNeverTexted() {
        relay().text(PhoneRelay.encodeRecall(recall))
        relay().text(PhoneRelay.encodeBreach(breach))

        assertEquals(0, texted)
        val result = RelayResult(breach.token, breach.occurredAtMillis, RelayOutcome.RECALLED)
        assertEquals(listOf<RelayResult?>(result, result), published)
    }

    @Test
    fun aRecallAfterTheTextsReportsThatTheyWereSent() {
        relay().text(PhoneRelay.encodeBreach(breach))
        relay().text(PhoneRelay.encodeRecall(recall))

        assertEquals(1, texted)
        val result = RelayResult(breach.token, breach.occurredAtMillis, RelayOutcome.TEXTED)
        assertEquals(listOf<RelayResult?>(result, result), published)
    }

    @Test
    fun aRecallOfAnotherBreachLeavesThisOneToBeTexted() {
        relay().text(PhoneRelay.encodeRecall(recall.copy(token = 41)))
        relay().text(PhoneRelay.encodeBreach(breach))

        assertEquals(1, texted)
    }
}
