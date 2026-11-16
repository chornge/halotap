package com.halotap.app.wear

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.halotap.app.DisarmSecret
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * First run, which is the only chance the user gets to set this up.
 *
 * `PinSetupFlow` already has shared tests, and they are the right place for the rules. This
 * covers the part that is only true once the rules are wired to a keypad: that a PIN cannot
 * be set without being typed twice, that saying so is visible when they differ, and that
 * nothing is handed back to be saved until the flow says it is complete.
 *
 * The stake is specific. A PIN mistyped during setup is a PIN the user cannot enter under
 * pressure later, and the only way out of that is clearing app data.
 */
@RunWith(AndroidJUnit4::class)
class SetupScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private var chosen: Pair<DisarmSecret, DisarmSecret?>? = null

    @Test
    fun aPinIsNotAcceptedUntilItHasBeenTypedTwice() {
        start()

        compose.onNodeWithText("Choose a PIN").assertIsDisplayed()
        type(PIN)

        compose.onNodeWithText("Enter it again").assertIsDisplayed()
        assertNull(chosen, "a PIN was saved after a single entry")
    }

    @Test
    fun aMismatchSaysSoAndStartsOver() {
        start()
        type(PIN)

        type("9999")

        compose.onNodeWithText("Did not match. Start again").assertIsDisplayed()
        assertNull(chosen, "a mismatched PIN was saved anyway")
    }

    @Test
    fun aMatchingPairOffersTheDuressCodeAndCanSkipIt() {
        start()
        type(PIN)
        type(PIN)

        compose.onNodeWithText("Duress code?").assertIsDisplayed()
        compose.onNodeWithText("Skip").performClick()

        val (secret, duress) = requireNotNull(chosen) { "setup finished without saving a PIN" }
        assertTrue(secret.matches(PIN))
        assertNull(duress, "a duress code was invented for a user who skipped it")
    }

    @Test
    fun aDuressCodeThatMatchesThePinIsRefused() {
        start()
        type(PIN)
        type(PIN)
        compose.onNodeWithText("Set").performClick()

        compose.onNodeWithText("Choose a duress code").assertIsDisplayed()
        type(PIN)

        // Accepting it would be the worst of both: the user believes they have a silent
        // alarm, and the code that disarms is the code that raises it.
        compose.onNodeWithText("Must differ from your PIN").assertIsDisplayed()
        assertNull(chosen, "a duress code identical to the PIN was accepted")

        type(DURESS)

        val (secret, duress) = requireNotNull(chosen) { "setup finished without saving a PIN" }
        assertTrue(secret.matches(PIN))
        assertTrue(requireNotNull(duress).matches(DURESS))
    }

    private fun start() {
        compose.setContent {
            SetupScreen(onSecretsChosen = { secret, duress -> chosen = secret to duress })
        }
    }

    private fun type(digits: String) {
        digits.forEach { compose.onNodeWithText(it.toString()).performClick() }
    }

    private companion object {
        const val PIN = "2468"
        const val DURESS = "1357"
    }
}
