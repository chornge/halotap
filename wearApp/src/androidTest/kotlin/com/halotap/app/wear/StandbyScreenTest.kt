package com.halotap.app.wear

import android.os.SystemClock
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.printToString
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.halotap.app.BreachReason
import com.halotap.app.DisarmSecret
import com.halotap.app.StandbySession
import com.halotap.app.settings.InMemoryArmedMarkerStore
import com.halotap.app.settings.InMemoryStandDownPenaltyStore
import com.halotap.app.wear.alarm.Breaches
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The clock is frozen: the disarm confirmation clears itself and an open challenge ticks
 * forever, so a running clock would hide the confirmation and keep `waitForIdle` waiting.
 */
@RunWith(AndroidJUnit4::class)
class StandbyScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val breaches = RecordingBreaches()
    private val markers = InMemoryArmedMarkerStore()
    private val penalties = InMemoryStandDownPenaltyStore()
    private var openedSettings = 0

    // Bumping this builds a fresh screen in the same composition, so one test can compare
    // two journeys.
    private val generation = mutableIntStateOf(0)

    private val secret = mutableStateOf(DisarmSecret.ofPin(PIN))
    private val duressSecret = mutableStateOf(DisarmSecret.ofPin(DURESS))

    @Before
    fun freezeTheClock() {
        compose.mainClock.autoAdvance = false
    }

    @Test
    fun idleAsksForAHoldAndOffersTheWayIntoSettings() {
        startScreen()

        compose.onNodeWithText("HOLD").assertIsDisplayed()
        compose.onNodeWithText("Press and hold to arm").assertIsDisplayed()
        compose.onNodeWithText("settings").assertIsDisplayed()
    }

    @Test
    fun holdingArmsTheWatchAndTakesSettingsAway() {
        startScreen()

        hold()

        compose.onNodeWithText("ON WATCH").assertIsDisplayed()
        compose.onNodeWithText("Release when safe").assertIsDisplayed()
        compose.onNodeWithText("settings").assertDoesNotExist()
        assertEquals(0, openedSettings)
    }

    @Test
    fun releasingOpensTheChallengeWithTheDeadlineAlreadyHandedOver() {
        startScreen()

        hold()
        release()

        compose.onNodeWithText("2 tries left").assertIsDisplayed()
        compose.onNodeWithText(PIN_PLACEHOLDER).assertIsDisplayed()
        assertEquals(listOf("challengeOpened"), breaches.calls)
    }

    @Test
    fun theCorrectPinDisarmsAndCallsTheAlarmOff() {
        startScreen()
        hold()
        release()

        type(PIN)

        compose.onNodeWithText("Disarmed").assertIsDisplayed()
        compose.onNodeWithText("Stay safe").assertIsDisplayed()
        assertContains(breaches.calls, "standDown")
        assertTrue(breaches.calls.none { it.startsWith("breachNow") }, breaches.calls.toString())

        advance(millis = 700)
        compose.onNodeWithText("HOLD").assertIsDisplayed()
        assertEquals(null, markers.load())
    }

    /**
     * Compares the whole rendered trees, not just "Disarmed": any difference an onlooker could
     * spot must fail.
     */
    @Test
    fun theDuressCodeIsDrawnExactlyLikeARealDisarmAndAlertsAnyway() {
        startScreen()
        hold()
        release()
        type(PIN)
        val realDisarm = rendered()
        val afterRealDisarm = breaches.calls.toList()

        restartScreen()
        hold()
        release()
        type(DURESS)
        val duress = rendered()

        assertEquals(realDisarm, duress, "the duress screen is distinguishable from a disarm")

        val afterDuress = breaches.calls.drop(afterRealDisarm.size)
        assertContains(afterDuress, "breachNow:${BreachReason.DURESS}")
        // Standing down would cancel the escalation that was just raised.
        assertTrue("standDown" !in afterDuress, afterDuress.toString())
    }

    @Test
    fun runningOutOfAttemptsRaisesTheAlert() {
        startScreen()
        hold()
        release()

        type(WRONG_PIN)
        compose.onNodeWithText("Last try").assertIsDisplayed()

        type(WRONG_PIN)
        compose.onNodeWithText("Alert").assertIsDisplayed()
        compose.onNodeWithText("Alerting contacts…").assertIsDisplayed()
        assertContains(breaches.calls, "breachNow:${BreachReason.WRONG_SECRET}")

        breaches.report("sms=delivered")
        settle()
        compose.onNodeWithText("Contacts alerted").assertIsDisplayed()
    }

    @Test
    fun theAlertIsAWayBackToAUsableWatchRatherThanADeadEnd() {
        startScreen()
        hold()
        release()
        type(WRONG_PIN)
        type(WRONG_PIN)

        compose.onNodeWithText("I'm safe").performClick()
        settle()
        compose.onNodeWithText("PIN to stand down").assertIsDisplayed()

        type(PIN)

        compose.onNodeWithText("HOLD").assertIsDisplayed()
        assertContains(breaches.calls, "alertCleared")
        assertTrue(breaches.calls.none { it == "standDown" }, breaches.calls.toString())
    }

    /**
     * Asserted before the clock advances, so a restore done in a `LaunchedEffect` rather than
     * the initial `remember` would be caught showing HOLD.
     */
    @Test
    fun anInterruptedHoldIsBackOnWatchInTheVeryFirstFrame() {
        startScreen(restoring = SystemClock.elapsedRealtime(), settle = false)

        compose.onNodeWithText("ON WATCH").assertExists()
        compose.onNodeWithText("HOLD").assertDoesNotExist()
    }

    @Test
    fun aRestoredHoldKeepsTheDeadlineHandedOverBeforeTheTeardown() {
        val deadline = SystemClock.elapsedRealtime() + 60_000
        breaches.openDeadline = deadline

        startScreen(restoring = SystemClock.elapsedRealtime())

        compose.onNodeWithText("Hold to resume", substring = true).assertIsDisplayed()
        assertEquals(deadline, breaches.deadlines.last())
    }

    /** A call or a dialog cancels the gesture; that must not start the ten-second challenge. */
    @Test
    fun anInterruptedHoldStaysOnWatchButOnADeadline() {
        startScreen()

        interrupt()

        compose.onNodeWithText("ON WATCH").assertIsDisplayed()
        compose.onNodeWithText("Hold to resume", substring = true).assertIsDisplayed()
        compose.onNodeWithText(PIN_PLACEHOLDER).assertDoesNotExist()
        val handedOver = breaches.deadlines.single()
        val expected = SystemClock.elapsedRealtime() + StandbySession.DEFAULT_INTERRUPTED_GRACE_MILLIS
        assertTrue(handedOver in expected - 5_000..expected, "deadline $handedOver, expected about $expected")
        assertTrue(breaches.calls.none { it.startsWith("breachNow") }, breaches.calls.toString())
    }

    @Test
    fun holdingAgainResumesTheHoldAndCallsTheDeadlineOff() {
        startScreen()
        interrupt()

        hold()

        compose.onNodeWithText("Release when safe").assertIsDisplayed()
        assertEquals("standDown", breaches.calls.last())
        assertTrue(markers.load() != null, "a resumed hold must still survive a teardown")
    }

    @Test
    fun aWrongPinHandsTheFreshDeadlineOver() {
        startScreen()
        hold()
        release()

        type(WRONG_PIN)

        assertEquals(2, breaches.deadlines.size, breaches.deadlines.toString())
        assertTrue(breaches.deadlines[1] > breaches.deadlines[0], breaches.deadlines.toString())
    }

    /**
     * Launching reloads the settings once the phone's copy is caught up, which hands the screen
     * new secret objects for the same codes, possibly mid-hold.
     */
    @Test
    fun theCorrectPinStillDisarmsAfterTheSettingsReloadMidHold() {
        startScreen()
        hold()

        reloadSecrets(pin = PIN)
        release()
        type(PIN)

        compose.onNodeWithText("Disarmed").assertIsDisplayed()
        assertContains(breaches.calls, "standDown")
        assertTrue(breaches.calls.none { it.startsWith("breachNow") }, breaches.calls.toString())
    }

    @Test
    fun aHoldStartedBeforeANewCodeArrivesIsDisarmedByTheNewCode() {
        startScreen()
        interrupt()

        reloadSecrets(pin = NEW_PIN)
        hold()
        release()
        type(NEW_PIN)

        compose.onNodeWithText("Disarmed").assertIsDisplayed()
        assertTrue(breaches.calls.none { it.startsWith("breachNow") }, breaches.calls.toString())
    }

    /** A crash mid-hold has no deadline to fall back on, only the lease. */
    @Test
    fun anUnbrokenHoldLeasesTheSystemADeadlineAndRenewsIt() {
        startScreen()

        hold()
        val expected = SystemClock.elapsedRealtime() + StandbySession.DEFAULT_INTERRUPTED_GRACE_MILLIS
        val first = breaches.leases.single()
        assertTrue(first in expected - 5_000..expected, "lease $first, expected about $expected")

        advance(StandbySession.HOLD_LEASE_RENEW_MILLIS)
        assertEquals(2, breaches.leases.size, breaches.leases.toString())
    }

    @Test
    fun releasingEndsTheLeaseWithTheChallengeDeadline() {
        startScreen()
        hold()

        release()
        advance(StandbySession.HOLD_LEASE_RENEW_MILLIS)

        assertEquals(1, breaches.leases.size, breaches.leases.toString())
        assertEquals("challengeOpened", breaches.calls.last())
    }

    private fun reloadSecrets(pin: String) {
        compose.runOnUiThread {
            secret.value = DisarmSecret.ofPin(pin)
            duressSecret.value = DisarmSecret.ofPin(DURESS)
        }
        settle()
    }

    private fun startScreen(restoring: Long? = null, settle: Boolean = true) {
        markers.save(restoring)
        compose.setContent {
            key(generation.intValue) {
                StandbyScreen(
                    secret = secret.value,
                    duressSecret = duressSecret.value,
                    breaches = breaches,
                    armedMarkers = markers,
                    standDownPenalties = penalties,
                    onOpenSettings = { openedSettings++ },
                )
            }
        }
        if (settle) settle()
    }

    private fun restartScreen() {
        compose.runOnUiThread { generation.intValue++ }
        settle()
    }

    /** Node ids keep counting up for the composition's life, so they are stripped. */
    private fun rendered(): String = compose.onRoot()
        .printToString(maxDepth = Int.MAX_VALUE)
        .replace(Regex("Node #\\d+"), "Node")

    private fun hold() {
        compose.onRoot().performTouchInput { down(center) }
        settle()
    }

    private fun release() {
        compose.onRoot().performTouchInput { up() }
        settle()
    }

    private fun interrupt() {
        compose.onRoot().performTouchInput {
            down(center)
            cancel()
        }
        settle()
    }

    private fun type(digits: String) {
        digits.forEach { digit ->
            compose.onNodeWithText(digit.toString()).performClick()
            settle()
        }
    }

    /** Two frames: an effect that sets state on the first frame needs a second to be drawn. */
    private fun settle() {
        repeat(times = 2) {
            compose.mainClock.advanceTimeByFrame()
            compose.waitForIdle()
        }
    }

    private fun advance(millis: Long) {
        compose.mainClock.advanceTimeBy(millis)
        compose.waitForIdle()
    }

    private companion object {
        const val PIN = "2468"
        const val DURESS = "1357"
        const val WRONG_PIN = "9999"
        const val NEW_PIN = "8642"
        const val PIN_PLACEHOLDER = "····"
    }
}

/** Stands in for the real coordinator, which would set an alarm and attempt a real escalation. */
private class RecordingBreaches : Breaches {

    val calls = mutableListOf<String>()
    val deadlines = mutableListOf<Long>()
    val leases = mutableListOf<Long>()
    var openDeadline = 0L
    private val summary = MutableStateFlow<String?>(null)

    fun report(outcome: String) {
        summary.value = outcome
    }

    override fun challengeOpened(deadlineElapsedRealtime: Long) {
        // Handed over again by the effect that ticks it; recorded once per deadline.
        if (deadlines.lastOrNull() != deadlineElapsedRealtime) {
            calls += "challengeOpened"
            deadlines += deadlineElapsedRealtime
        }
    }

    override fun holdLeased(untilElapsedRealtime: Long) {
        leases += untilElapsedRealtime
    }

    override fun openDeadline(): Long = openDeadline

    override fun handledDeadline(): Long = 0L

    override fun standDown() {
        calls += "standDown"
    }

    override fun alertCleared() {
        calls += "alertCleared"
    }

    override fun breachNow(reason: BreachReason) {
        calls += "breachNow:$reason"
    }

    override fun summaries(): Flow<String?> = summary
}
