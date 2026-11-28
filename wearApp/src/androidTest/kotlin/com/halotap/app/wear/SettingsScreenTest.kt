package com.halotap.app.wear

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.halotap.app.CodeGate
import com.halotap.app.DisarmSecret
import com.halotap.app.escalation.BreachReach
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
    fun changingThePinAsksForTheCurrentOneFirst() {
        startScreen()

        compose.onNodeWithText("Change PIN").performClick()
        settle()

        compose.onNodeWithText("Current PIN").assertIsDisplayed()
        compose.onNodeWithText("New PIN").assertDoesNotExist()
    }

    @Test
    fun theCurrentPinOpensTheEditor() {
        startScreen()

        compose.onNodeWithText("Change PIN").performClick()
        enter("1234")

        compose.onNodeWithText("New PIN").assertIsDisplayed()
    }

    @Test
    fun aWrongPinIsRefusedAndStartsTheWait() {
        startScreen()

        compose.onNodeWithText("Change PIN").performClick()
        enter("0000")

        compose.onNodeWithText("New PIN").assertDoesNotExist()
        compose.onNodeWithText("Wait 2s").assertIsDisplayed()
        assertEquals(1, penalties.loadFailures())
    }

    @Test
    fun theDuressCodeDoesNotOpenIt() {
        startScreen()

        compose.onNodeWithText("Change PIN").performClick()
        enter(duress.encoded)

        compose.onNodeWithText("New PIN").assertDoesNotExist()
        assertEquals(1, penalties.loadFailures())
        assertTrue(changedSecrets.isEmpty())
    }

    @Test
    fun removingTheDuressCodeNeedsThePinToo() {
        startScreen()

        compose.onNodeWithText("Remove duress").performClick()
        settle()
        compose.onNodeWithText("Current PIN").assertIsDisplayed()
        assertTrue(changedDuress.isEmpty(), "nothing is removed before the PIN is entered")

        enter("1234")

        assertEquals(1, changedDuress.size)
        assertNull(changedDuress.single())
        compose.onNodeWithText("Change PIN").assertIsDisplayed()
    }

    @Test
    fun aSwipeBackLeavesTheEditor() {
        startScreen()

        compose.onNodeWithText("Change PIN").performClick()
        settle()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        settle()

        compose.onNodeWithText("Current PIN").assertDoesNotExist()
        compose.onNodeWithText("Change PIN").assertIsDisplayed()
    }

    private fun startScreen(reach: List<BreachReach.Line> = emptyList()) {
        compose.setContent {
            SettingsScreen(
                settings = HalotapSettings(secret = pin, duressSecret = duress),
                lastAlert = null,
                reach = reach,
                codeGate = CodeGate(pin, penalties),
                onSecretChanged = { changedSecrets += it },
                onDuressChanged = { changedDuress += it },
                onClose = {},
            )
        }
        settle()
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
}
