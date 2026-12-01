package com.halotap.app.setup

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.halotap.app.BreachReason
import com.halotap.app.escalation.BreachMessages
import com.halotap.app.escalation.ChannelForm
import com.halotap.app.escalation.ChannelFormResult
import com.halotap.app.escalation.ChannelKind
import com.halotap.app.escalation.EmergencyContact
import com.halotap.app.escalation.HttpEscalationConfig
import com.halotap.app.settings.InMemorySettingsStore
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

/** The phone's setup screen against an in-memory store, which is what every change is saved to. */
@RunWith(AndroidJUnit4::class)
class SetupScreenTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val ada = EmergencyContact("Ada", "+15550100")
    private val sam = EmergencyContact("Sam", "+15550101")
    private val store = InMemorySettingsStore()
    private var settings by mutableStateOf(store.load())
    private var changes = 0
    private var textingRequests = 0

    private fun show(textingAllowed: Boolean = false) {
        settings = store.load()
        compose.setContent {
            MaterialTheme {
                SetupScreen(
                    store = store,
                    onPickContact = {},
                    settings = settings,
                    textingAllowed = textingAllowed,
                    onAllowTexting = { textingRequests++ },
                    onSettingsChanged = {
                        changes++
                        settings = store.load()
                    },
                )
            }
        }
    }

    @Test
    fun warnsThatNoOneWillBeAlertedUntilThereIsAContact() {
        show()
        compose.onNodeWithText("No one will be alerted yet", substring = true).assertExists()

        store.saveContacts(listOf(ada))
        settings = store.load()

        compose.onNodeWithText("No one will be alerted yet", substring = true).assertDoesNotExist()
    }

    @Test
    fun removingAContactSavesTheShorterList() {
        store.saveContacts(listOf(ada, sam))
        show()

        compose.onAllNodesWithText("Remove")[0].performScrollTo().performClick()

        assertEquals(listOf(sam), store.load().contacts)
        assertEquals(1, changes)
    }

    @Test
    fun aCustomMessageIsPreviewedWithTheDuressWarningBeforeItIsSaved() {
        show()
        val message = "Call Sam first."

        compose.onNodeWithText("Your message").performScrollTo().performTextInput(message)

        compose.onNodeWithText(BreachMessages.forBreach(BreachReason.DURESS, message))
            .performScrollTo()
            .assertExists()
        assertNull(store.load().alertMessage, "previewing saved the message")

        compose.onNodeWithText("Save message").performScrollTo().performClick()

        assertEquals(message, store.load().alertMessage)
    }

    @Test
    fun aWebhookThatIsNotHttpsIsRefusedAndNothingIsSaved() {
        show()
        val plain = "http://example.test/hook"
        val refused = ChannelForm.parse(ChannelKind.WEBHOOK, url = plain)
        val reason = assertIs<ChannelFormResult.Invalid>(refused).reason

        compose.onNodeWithText("Webhook").performScrollTo().performClick()
        compose.onNodeWithText("HTTPS URL").performScrollTo().performTextInput(plain)
        compose.onNodeWithText("Save channel").performScrollTo().performClick()

        compose.onNodeWithText(reason).performScrollTo().assertExists()
        assertNull(store.load().http)
        assertEquals(0, changes)
    }

    @Test
    fun anHttpsWebhookIsSaved() {
        show()
        val url = "https://example.test/hook"

        compose.onNodeWithText("Webhook").performScrollTo().performClick()
        compose.onNodeWithText("HTTPS URL").performScrollTo().performTextInput(url)
        compose.onNodeWithText("Save channel").performScrollTo().performClick()

        assertEquals(url, assertIs<HttpEscalationConfig.Webhook>(store.load().http).url)
        assertEquals(1, changes)
    }

    @Test
    fun allowingTextingAsksForThePermission() {
        show(textingAllowed = false)

        compose.onNodeWithText("Allow texting").performScrollTo().performClick()

        assertEquals(1, textingRequests)
    }

    @Test
    fun noPermissionIsAskedForOnceTextingIsAllowed() {
        show(textingAllowed = true)

        compose.onNodeWithText("Allow texting").assertDoesNotExist()
        compose.onNodeWithText("this phone texts your contacts", substring = true).assertExists()
    }
}
