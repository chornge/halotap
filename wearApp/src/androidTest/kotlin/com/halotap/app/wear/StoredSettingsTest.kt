package com.halotap.app.wear

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.wear.compose.material3.Text
import com.halotap.app.escalation.EmergencyContact
import com.halotap.app.settings.KeystoreSettingsStore
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class StoredSettingsTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val context: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    private val preferencesName = "halotap.settings.stored-settings-test"

    private fun store() = KeystoreSettingsStore(context, preferencesName)

    @Before
    @After
    fun clearPreferences() {
        context.getSharedPreferences(preferencesName, Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test
    fun contactsSavedWhileTheScreenShowsAppearOnIt() {
        val shown = store()
        compose.setContent {
            val settings by rememberStoredSettings(shown)
            Text(settings.contacts.joinToString { it.name })
        }
        compose.waitForIdle()

        store().saveContacts(listOf(EmergencyContact("Ada", "+15550001")))

        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithText("Ada").fetchSemanticsNodes().isNotEmpty()
        }
    }
}
