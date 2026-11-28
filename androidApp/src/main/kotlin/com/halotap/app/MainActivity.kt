package com.halotap.app

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.halotap.app.settings.KeystoreSettingsStore
import com.halotap.app.setup.SetupScreen
import com.halotap.app.sync.SettingsPublisher
import com.halotap.app.setup.pickContactIntent
import com.halotap.app.setup.resolvePickedContact

/** Phone-side setup; Wear OS has no contact picker, so contacts are chosen here. */
class MainActivity : ComponentActivity() {

    private lateinit var publisher: SettingsPublisher

    /** Whether this phone may text for the watch; re-read on resume, since it is granted outside. */
    private var textingAllowed by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        val store = KeystoreSettingsStore(applicationContext)
        publisher = SettingsPublisher(applicationContext)

        // Both codes live only on the watch: clear any copy at rest here.
        store.saveSecret(secret = null)
        store.saveDuressSecret(secret = null)

        setContent {
            val context = LocalContext.current
            var settings by remember { mutableStateOf(store.load()) }

            // Every change is published immediately; there is deliberately no manual sync.
            fun reload() {
                settings = store.load()
                publisher.publish(settings, stampMillis = System.currentTimeMillis())
            }

            val askToText = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission(),
            ) { refreshTexting() }

            val pickContact = rememberLauncherForActivityResult(
                ActivityResultContracts.StartActivityForResult(),
            ) { result ->
                if (result.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult
                context.resolvePickedContact(result.data)?.let { contact ->
                    // Skip a number already listed so no one is texted twice.
                    val existing = settings.contacts.none { it.phoneNumber == contact.phoneNumber }
                    if (existing) {
                        store.saveContacts(settings.contacts + contact)
                        reload()
                    }
                }
            }

            MaterialTheme {
                Surface {
                    SetupScreen(
                        store = store,
                        settings = settings,
                        textingAllowed = textingAllowed,
                        onAllowTexting = { askToText.launch(Manifest.permission.SEND_SMS) },
                        onPickContact = { pickContact.launch(pickContactIntent()) },
                        onSettingsChanged = ::reload,
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshTexting()
    }

    private fun refreshTexting() {
        textingAllowed =
            checkSelfPermission(Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED
        publisher.publishTexting(textingAllowed)
    }
}
