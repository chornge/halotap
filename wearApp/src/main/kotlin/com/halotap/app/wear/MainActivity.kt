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
import com.halotap.app.CodeGate
import com.halotap.app.escalation.BreachReach
import com.halotap.app.settings.AndroidArmedMarkerStore
import com.halotap.app.settings.AndroidStandDownPenaltyStore
import com.halotap.app.settings.ArmedMarkerStore
import com.halotap.app.settings.KeystoreSettingsStore
import com.halotap.app.settings.SettingsStore
import com.halotap.app.settings.StandDownPenaltyStore
import com.halotap.app.wear.alarm.BreachCoordinator
import com.halotap.app.wear.alarm.RelayResults
import com.halotap.app.wear.alarm.WatchRadio
import com.halotap.app.wear.sync.PhoneCapability
import com.halotap.app.wear.sync.SettingsCatchUp

/**
 * `POST_NOTIFICATIONS` must be requested here from API 33: ungranted, the power-loss notice
 * shown after a reboot is silently dropped, and a boot receiver has no screen to ask on.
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

        // The screen must not sleep mid-hold: blanking drops the touch and fires the challenge.
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        store = KeystoreSettingsStore(applicationContext)
        armedMarkers = AndroidArmedMarkerStore(applicationContext)
        standDownPenalties = AndroidStandDownPenaltyStore(applicationContext)
        breaches = BreachCoordinator(applicationContext)

        // Asked up front: a permission dialog must never appear during a breach.
        requestPermissions.launch(permissionsNeeded())

        setContent {
            var settings by remember { mutableStateOf(store.load()) }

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
                    var phoneTexts by remember { mutableStateOf<Boolean?>(null) }
                    LaunchedEffect(Unit) { phoneTexts = PhoneCapability.read(applicationContext) }

                    SettingsScreen(
                        settings = settings,
                        lastAlert = store.loadLastAlert()?.let(RelayResults(applicationContext)::settle),
                        reach = BreachReach.wearOs(
                            contactCount = settings.contacts.size,
                            watchTexts = WatchRadio.canText(applicationContext),
                            phoneTexts = phoneTexts,
                            channel = settings.http,
                        ),
                        codeGate = remember(secret, settings.duressSecret) {
                            CodeGate(secret, settings.duressSecret, standDownPenalties)
                        },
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
