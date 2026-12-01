package com.halotap.app.wear

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.halotap.app.BreachReason
import com.halotap.app.CodeGate
import com.halotap.app.DisarmSecret
import com.halotap.app.escalation.BreachReach
import com.halotap.app.settings.AlertRecord
import com.halotap.app.settings.HalotapSettings
import com.halotap.app.settings.InMemoryStandDownPenaltyStore
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Frozen clock: the wait caption ticks forever, which would keep `waitForIdle` waiting. */
@RunWith(AndroidJUnit4::class)
class SettingsScreenTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val pin = DisarmSecret.ofPin("1234")
    private val duress = DisarmSecret.ofPin("9876")
    private val penalties = InMemoryStandDownPenaltyStore()
    private val changedSecrets = mutableListOf<DisarmSecret>()
    private val changedDuress = mutableListOf<DisarmSecret?>()

    @Before
    fun freezeTheClock() {
        compose.mainClock.autoAdvance = false
    }

    @Test
    fun theScreenSaysWhatABreachWillDo() {
        startScreen(
            reach = BreachReach.wearOs(
                contactCount = 2,
                watchTexts = false,
                phoneTexts = null,
                channel = null,
            ),
        )

        compose.onNodeWithText(
            "This watch cannot text. Open the Halotap phone app to let your phone text for it.",
        ).assertIsDisplayed()
    }

    @Test
    fun theLastAlertAndTheDuressRowsAreNotOnTheFirstPage() {
        startScreen(lastAlert = ALERT)

        compose.onNodeWithText("Security").assertIsDisplayed()
        compose.onNodeWithText("Last alert", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Change duress").assertDoesNotExist()
        compose.onNodeWithText("Remove duress").assertDoesNotExist()
    }

    @Test
    fun securityAsksForThePinFirst() {
        startScreen()

        compose.onNodeWithText("Security").performClick()
        settle()

        compose.onNodeWithText("Current PIN").assertIsDisplayed()
        compose.onNodeWithText("Change PIN").assertDoesNotExist()
    }

    @Test
    fun thePinShowsTheLastAlertAndTheDuressRows() {
        startScreen(lastAlert = ALERT)

        openSecurity("1234")

        compose.onNodeWithText("Last alert", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Contacts alerted").assertIsDisplayed()
        compose.onNodeWithText("Change duress").assertIsDisplayed()
        compose.onNodeWithText("Remove duress").assertIsDisplayed()
    }

    @Test
    fun aWrongPinIsRefusedAndStartsTheWait() {
        startScreen()

        openSecurity("0000")

        compose.onNodeWithText("Change PIN").assertDoesNotExist()
        compose.onNodeWithText("Wait 2s").assertIsDisplayed()
        assertEquals(1, penalties.loadFailures())
    }

    /** "Wrong PIN" here would tell whoever forced the duress code that it is not the PIN. */
    @Test
    fun theDuressCodeOpensADecoyThatRevealsNothing() {
        startScreen(lastAlert = ALERT)

        openSecurity(duress.encoded)

        compose.onNodeWithText("No alerts yet").assertIsDisplayed()
        compose.onNodeWithText("Set duress code").assertIsDisplayed()
        compose.onNodeWithText("Last alert", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Change duress").assertDoesNotExist()
        compose.onNodeWithText("Remove duress").assertDoesNotExist()
        assertEquals(0, penalties.loadFailures())
    }

    @Test
    fun aPinChangedInTheDecoyIsNotSaved() {
        startScreen()
        openSecurity(duress.encoded)

        compose.onNodeWithText("Change PIN").performClick()
        enter("5555")
        enter("5555")

        compose.onNodeWithText("Security").assertIsDisplayed()
        assertTrue(changedSecrets.isEmpty(), changedSecrets.toString())
    }

    @Test
    fun aPinChangedForRealIsSavedWithoutAskingTwice() {
        startScreen()
        openSecurity("1234")

        compose.onNodeWithText("Change PIN").performClick()
        enter("5555")
        enter("5555")

        assertTrue(changedSecrets.single().matches("5555"), changedSecrets.toString())
    }

    @Test
    fun removingTheDuressCodeTakesThePin() {
        startScreen()

        openSecurity("1234")
        compose.onNodeWithText("Remove duress").performClick()
        settle()

        assertEquals(1, changedDuress.size)
        assertNull(changedDuress.single())
    }

    @Test
    fun aSwipeBackLeavesThePinPad() {
        startScreen()

        compose.onNodeWithText("Security").performClick()
        settle()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        settle()

        compose.onNodeWithText("Current PIN").assertDoesNotExist()
        compose.onNodeWithText("Security").assertIsDisplayed()
    }

    private fun startScreen(
        reach: List<BreachReach.Line> = emptyList(),
        lastAlert: AlertRecord? = null,
    ) {
        compose.setContent {
            SettingsScreen(
                settings = HalotapSettings(secret = pin, duressSecret = duress),
                lastAlert = lastAlert,
                reach = reach,
                codeGate = CodeGate(pin, duress, penalties),
                onSecretChanged = { changedSecrets += it },
                onDuressChanged = { changedDuress += it },
                onClose = {},
            )
        }
        settle()
    }

    private fun openSecurity(code: String) {
        compose.onNodeWithText("Security").performClick()
        enter(code)
    }

    private fun enter(code: String) {
        settle()
        code.forEach { digit ->
            compose.onNodeWithText(digit.toString()).performClick()
            settle()
        }
    }

    private fun settle() {
        compose.mainClock.advanceTimeBy(milliseconds = 250)
        compose.waitForIdle()
    }

    private companion object {
        val ALERT = AlertRecord(
            occurredAtMillis = 1_700_000_000_000,
            reason = BreachReason.DURESS,
            detail = "sms=delivered",
        )
    }
}
