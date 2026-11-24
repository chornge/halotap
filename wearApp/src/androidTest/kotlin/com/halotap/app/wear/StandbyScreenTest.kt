package com.halotap.app.wear

import android.os.SystemClock
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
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
 * The standby screen, driven the way a user drives it.
 *
 * [StandbySession] is already covered by the shared tests, which is where the rules about
 * attempts and deadlines belong. What they cannot see is the part that has actually broken:
 * what gets *drawn*, and what the screen asks for on the way. A duress code is supposed to
 * draw an ordinary "Disarmed" and alert anyway, and on watchOS it drew a convincing disarm and
 * sent nothing at all for exactly one release -- the state machine was right the whole time.
 * That bug is invisible to a session test and obvious here.
 *
 * The clock is frozen ([Before]) rather than left to run. Everything on this screen is timed:
 * the disarm confirmation clears itself after 600ms, and a challenge ticks every 250ms
 * forever. Left running, the confirmation is gone before it can be asserted on, and
 * `waitForIdle` has an endless tick loop to wait for. Frozen, each test advances exactly the
 * time it means to and sees every frame in between.
 */
@RunWith(AndroidJUnit4::class)
class StandbyScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val breaches = RecordingBreaches()
    private val markers = InMemoryArmedMarkerStore()
    private val penalties = InMemoryStandDownPenaltyStore()
    private var openedSettings = 0

    // Bumping this builds a brand-new screen in the same composition, so one test can run the
    // same journey twice and compare. Two tests could not: JUnit gives no order, and sharing
    // a captured screen between them through a field is the kind of thing that passes locally
    // and fails on the machine that matters.
    private val generation = mutableIntStateOf(0)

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
        // Armed, the whole screen is a hold target. A stray tap must not be able to open a
        // menu over a walk that is already being timed.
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
        // By the time the keypad is on screen the system has been told when the deadline is,
        // so a watch switched off during the next ten seconds still breaches. Handing it over
        // any later than this -- on the first tick, say -- would leave that window uncovered,
        // and this is the assertion that would notice.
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

        // The confirmation is not a dead end: it clears itself and the watch is ready for the
        // next walk. watchOS cannot close itself, so Wear does not either.
        advance(millis = 700)
        compose.onNodeWithText("HOLD").assertIsDisplayed()
        assertEquals(null, markers.load())
    }

    /**
     * The invariant the whole duress feature rests on, asserted as an equality rather than as
     * a list of things that happen to look the same.
     *
     * Checking for "Disarmed" would pass against a screen that also drew a red border, a
     * different caption, or anything else an onlooker could learn to spot. Comparing the two
     * rendered trees is the actual requirement: not similar, identical.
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

        // And the half that cannot be seen: it alerted. Drawing the disarm perfectly while
        // sending nothing is the failure this pair of assertions exists to catch, and it is
        // the one that shipped.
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

        // Reported by the worker, not by this screen, which may be gone by then.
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
        // The escalation is deliberately left running: it may still be waiting on the radio,
        // and this says the user is safe now, not that the contacts should be left guessing.
        assertContains(breaches.calls, "alertCleared")
        assertTrue(breaches.calls.none { it == "standDown" }, breaches.calls.toString())
    }

    /**
     * An incoming call tears the activity down mid-hold. The user must come back still on
     * watch, and must never see HOLD on the way.
     *
     * Asserted before the clock is advanced at all, which is what makes it a real test: nothing
     * launched as an effect has run yet, so a restore that happened in a `LaunchedEffect`
     * instead of in the initial `remember` would be caught showing HOLD here.
     */
    @Test
    fun anInterruptedHoldIsBackOnWatchInTheVeryFirstFrame() {
        startScreen(restoring = SystemClock.elapsedRealtime(), settle = false)

        compose.onNodeWithText("ON WATCH").assertExists()
        compose.onNodeWithText("HOLD").assertDoesNotExist()
    }

    // ---------------------------------------------------------------- driving the screen

    private fun startScreen(restoring: Long? = null, settle: Boolean = true) {
        markers.save(restoring)
        compose.setContent {
            key(generation.intValue) {
                StandbyScreen(
                    secret = DisarmSecret.ofPin(PIN),
                    duressSecret = DisarmSecret.ofPin(DURESS),
                    breaches = breaches,
                    armedMarkers = markers,
                    standDownPenalties = penalties,
                    onOpenSettings = { openedSettings++ },
                )
            }
        }
        if (settle) settle()
    }

    /** A brand-new screen, as though the app had been opened again. */
    private fun restartScreen() {
        compose.runOnUiThread { generation.intValue++ }
        settle()
    }

    /**
     * Everything the screen is showing, as text, with the part nobody can see removed.
     *
     * Semantics node ids count up for the life of the composition, so the second journey's
     * nodes are simply numbered higher than the first's. Every position, every string and
     * every action still has to match.
     */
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

    private fun type(digits: String) {
        digits.forEach { digit ->
            compose.onNodeWithText(digit.toString()).performClick()
            settle()
        }
    }

    /**
     * Let the screen catch up without letting it run away.
     *
     * Two frames, not one: an effect that starts on the first frame and sets state needs a
     * second to be drawn, which is every transition on this screen.
     */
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

        /** What the entry field shows before a digit is typed: four unfilled slots. */
        const val PIN_PLACEHOLDER = "····"
    }
}

/**
 * Stands in for [com.halotap.app.wear.alarm.BreachCoordinator], which would set a real exact
 * alarm and enqueue real work -- so an armed test would either have to let the alarm fire and
 * attempt a real escalation, or say nothing about escalation at all.
 */
private class RecordingBreaches : Breaches {

    val calls = mutableListOf<String>()
    private val summary = MutableStateFlow<String?>(null)

    /** What the worker came back with, which only it knows. */
    fun report(outcome: String) {
        summary.value = outcome
    }

    override fun challengeOpened(deadlineElapsedRealtime: Long) {
        calls += "challengeOpened"
    }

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
