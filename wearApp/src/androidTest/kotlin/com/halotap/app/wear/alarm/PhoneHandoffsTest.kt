package com.halotap.app.wear.alarm

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import com.halotap.app.escalation.PhoneRelay
import com.halotap.app.escalation.RelayOutcome
import com.halotap.app.escalation.RelayRecall
import com.halotap.app.escalation.RelayResult
import com.halotap.app.escalation.RelayedBreach
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PhoneHandoffsTest {

    private val context: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    private val handoffsName = "halotap.handoffs.test"
    private val resultsName = "halotap.relay-result.test"

    private val results get() = RelayResults(context, resultsName)

    private fun handoffs() = PhoneHandoffs(context, results, handoffsName)

    private val earlier = RelayedBreach(token = 40_000, occurredAtMillis = 1_000, message = "Help.")
    private val breach = RelayedBreach(token = 90_000, occurredAtMillis = 2_000, message = "Help.")

    private val published = mutableListOf<Map<String, Any?>>()
    private val publish: suspend (Map<String, Any?>) -> Unit = { published += it }

    private fun recallOf(breach: RelayedBreach) =
        PhoneRelay.encodeRecall(RelayRecall(breach.token, breach.occurredAtMillis))

    @BeforeTest
    @AfterTest
    fun clearPreferences() {
        listOf(handoffsName, resultsName).forEach {
            context.getSharedPreferences(it, Context.MODE_PRIVATE).edit().clear().commit()
        }
    }

    @Test
    fun aBreachHandedOverIsRecalled() = runBlocking {
        handoffs().handOver(breach, publish)

        assertTrue(handoffs().markRecalled(breach.token))
        assertTrue(handoffs().recall(breach.token, publish))
        assertEquals(listOf(PhoneRelay.encodeBreach(breach), recallOf(breach)), published)
    }

    @Test
    fun aBreachRecalledBeforeItsHandoverIsNeverPublished() = runBlocking {
        assertFalse(handoffs().markRecalled(breach.token))

        assertFailsWith<CancellationException> { handoffs().handOver(breach, publish) }
        assertEquals(emptyList(), published)
    }

    @Test
    fun anOrdinaryDisarmHasNothingToRecall() {
        assertFalse(handoffs().markRecalled(token = 0))
        assertFalse(handoffs().markRecalled(breach.token))
    }

    @Test
    fun aRecallNeverReplacesAnEarlierBreachThePhoneHasNotReported() = runBlocking {
        handoffs().handOver(earlier, publish)
        handoffs().handOver(breach, publish)

        assertFalse(handoffs().recall(breach.token, publish))
        assertEquals(PhoneRelay.encodeBreach(breach), published.last())
    }

    @Test
    fun aRecallGoesOutOnceTheEarlierBreachWasReported() = runBlocking {
        handoffs().handOver(earlier, publish)
        results.save(RelayResult(earlier.token, earlier.occurredAtMillis, RelayOutcome.TEXTED))
        handoffs().handOver(breach, publish)

        assertTrue(handoffs().recall(breach.token, publish))
        assertEquals(recallOf(breach), published.last())
    }

    @Test
    fun aRecallOfAnotherBreachSendsNothing() = runBlocking {
        handoffs().handOver(breach, publish)

        assertFalse(handoffs().recall(earlier.token, publish))
        assertEquals(listOf(PhoneRelay.encodeBreach(breach)), published)
    }

    @Test
    fun aRecallLandsAfterAHandoverStillInFlightEvenWhenItIsCanceled() = runBlocking(Dispatchers.Default) {
        val publishing = CompletableDeferred<Unit>()
        val platformAnswers = CompletableDeferred<Unit>()
        val handover = launch {
            handoffs().handOver(breach) { payload ->
                publishing.complete(Unit)
                platformAnswers.await()
                published += payload
            }
        }
        publishing.await()
        handover.cancel()

        val recall = async { handoffs().recall(breach.token, publish) }
        delay(timeMillis = 200)
        assertEquals(emptyList(), published, "the recall went out before the breach it recalls")

        platformAnswers.complete(Unit)
        assertTrue(recall.await())
        assertEquals(listOf(PhoneRelay.encodeBreach(breach), recallOf(breach)), published)
    }
}
