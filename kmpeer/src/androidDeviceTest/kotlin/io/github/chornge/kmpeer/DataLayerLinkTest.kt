package io.github.chornge.kmpeer

import android.content.Context
import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.gms.tasks.Tasks
import com.google.android.gms.wearable.Wearable
import java.util.concurrent.TimeUnit
import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.startCoroutine
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Against the device's real Play services, so it needs a device or emulator that has them. */
class DataLayerLinkTest {

    private val context: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    private val path = "/kmpeer-test/${System.nanoTime()}"

    private val link = DataLayerLink(context)

    @AfterTest
    fun deleteTheTestItems() {
        val uri = Uri.Builder().scheme("wear").path(path).build()
        Tasks.await(Wearable.getDataClient(context).deleteDataItems(uri), 30, TimeUnit.SECONDS)
    }

    @Test
    fun whatIsPublishedCanBeReadBack() {
        blocking { link.publish(path, mapOf("units" to "mi", "count" to 2)) }

        assertEquals(listOf(mapOf("units" to "mi", "count" to 2L)), blocking { link.received(path) })
    }

    @Test
    fun theLastWriteWins() {
        blocking { link.publish(path, mapOf("accent" to "green")) }
        blocking { link.publish(path, mapOf("accent" to "amber")) }

        assertEquals(listOf(mapOf("accent" to "amber")), blocking { link.received(path) })
    }

    @Test
    fun aPathNobodyPublishedIsEmpty() {
        assertTrue(blocking { link.received(path) }.isEmpty())
    }

    private fun <T> blocking(block: suspend () -> T): T {
        val done = java.util.concurrent.CountDownLatch(1)
        var outcome: Result<T>? = null
        block.startCoroutine(Continuation(EmptyCoroutineContext) { outcome = it; done.countDown() })
        assertTrue(done.await(30, TimeUnit.SECONDS), "the Data Layer did not answer")
        return outcome!!.getOrThrow()
    }
}
