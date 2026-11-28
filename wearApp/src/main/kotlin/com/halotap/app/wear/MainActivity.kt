package com.halotap.app.wear

import android.Manifest
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.halotap.app.settings.AndroidArmedMarkerStore
import com.halotap.app.settings.AndroidStandDownPenaltyStore
import com.halotap.app.settings.ArmedMarkerStore
import com.halotap.app.settings.KeystoreSettingsStore
import com.halotap.app.settings.SettingsStore
import com.halotap.app.settings.StandDownPenaltyStore
import com.halotap.app.wear.alarm.BreachCoordinator
import com.halotap.app.wear.sync.SettingsCatchUp

/**
 * Everything this app has to ask the user for, and nothing it does not.
 *
 * A function taking the API level rather than reading [Build.VERSION] inline, so the branch is
 * testable. `POST_NOTIFICATIONS` did not exist before API 33 and asking for it on an older
 * watch would be a dialog the user cannot answer.
 *
 * `POST_NOTIFICATIONS` is the one that was missing, and its absence was silent. It is declared
 * in the manifest, but nothing ever requested it, and from API 33 an ungranted
 * `NotificationManager.notify` is simply dropped. That took [BootReceiver]'s notice with it:
 * the only thing that tells a user their watch died mid-walk and sent nothing. An app that
 * quietly stops covering someone is the failure that notice exists to prevent, so it has to be
 * asked for here, while there is a screen to ask on. A receiver running after a reboot has no
 * way to ask for anything.
 */
internal fun permissionsNeeded(sdkInt: Int = Build.VERSION.SDK_INT): Array<String> = buildList {
    add(Manifest.permission.SEND_SMS)
    if (sdkInt >= Build.VERSION_CODES.TIRAMISU) {
        add(Manifest.permission.POST_NOTIFICATIONS)
    }
}.toTypedArray()

class MainActivity : ComponentActivity() {

    private val requestPermissions =
        registerForActivityResult(
            ActivityResultContracts.RequestMultiplePermissions(),
        ) { /* best effort */ }

    private lateinit var store: SettingsStore
    private lateinit var armedMarkers: ArmedMarkerStore
    private lateinit var standDownPenalties: StandDownPenaltyStore
    private lateinit var breaches: BreachCoordinator

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // The screen must not sleep mid-hold: a blanked screen would drop the touch and fire
        // the challenge while the user is still walking.
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        store = KeystoreSettingsStore(applicationContext)
        armedMarkers = AndroidArmedMarkerStore(applicationContext)
        standDownPenalties = AndroidStandDownPenaltyStore(applicationContext)
        breaches = BreachCoordinator(applicationContext)

        // Asked for up front, not at the moment of a breach. A permission dialog appearing
        // during an emergency would be both useless and dangerous.
        requestPermissions.launch(permissionsNeeded())

        setContent {
            var settings by remember { mutableStateOf(store.load()) }

            // Covers everything the listener service cannot: the app installed after the
            // contacts were chosen, or a watch that was off when they changed.
            LaunchedEffect(Unit) {
                if (SettingsCatchUp(applicationContext).refresh(store)) settings = store.load()
            }

            val secret = settings.secret
            if (secret == null) {
                SetupScreen(
                    onSecretsChosen = { chosen, duress ->
                        store.saveSecret(chosen)
                        store.saveDuressSecret(duress)
                        settings = store.load()
                    },
                )
            } else {
                var showingSettings by remember { mutableStateOf(false) }
                if (showingSettings) {
                    SettingsScreen(
                        settings = settings,
                        lastAlert = store.loadLastAlert(),
                        onSecretChanged = { chosen ->
                            store.saveSecret(chosen)
                            settings = store.load()
                        },
                        onDuressChanged = { duress ->
                            store.saveDuressSecret(duress)
                            settings = store.load()
                        },
                        onClose = { showingSettings = false },
                    )
                } else {
                    StandbyScreen(
                        secret = secret,
                        duressSecret = settings.duressSecret,
                        breaches = breaches,
                        armedMarkers = armedMarkers,
                        standDownPenalties = standDownPenalties,
                        onOpenSettings = { showingSettings = true },
                    )
                }
            }
        }
    }

}
