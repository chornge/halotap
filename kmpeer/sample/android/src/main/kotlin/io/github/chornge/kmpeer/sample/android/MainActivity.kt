package io.github.chornge.kmpeer.sample.android

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import io.github.chornge.kmpeer.DataLayerLink
import io.github.chornge.kmpeer.PeerLinkException
import io.github.chornge.kmpeer.sample.Accent
import io.github.chornge.kmpeer.sample.Paths
import io.github.chornge.kmpeer.sample.SampleSettings
import io.github.chornge.kmpeer.sample.Session
import io.github.chornge.kmpeer.sample.Units
import io.github.chornge.kmpeer.sample.Workout
import kotlinx.coroutines.launch

// Written from kmpeer's thread as well as the UI's, which Compose state allows.
internal object Phone {
    var settings by mutableStateOf(SampleSettings())
    var session by mutableStateOf<Session?>(null)
    var workout by mutableStateOf<Workout?>(null)
}

class MainActivity : ComponentActivity() {

    private val link by lazy { DataLayerLink(this) }
    private val saved by lazy { getSharedPreferences("sample", Context.MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Phone.settings = SampleSettings.from(saved.all)
        Phone.session = Session.from(saved.all)
        lifecycleScope.launch {
            link.received(Paths.WORKOUT).firstNotNullOfOrNull(Workout::from)?.let { Phone.workout = it }
        }
        follow(intent)
        setContent {
            val accent = Color(Phone.settings.accent.argb)
            MaterialTheme(
                colorScheme = lightColorScheme(
                    primary = accent,
                    secondaryContainer = accent.copy(alpha = 0.2f),
                ),
            ) {
                PhoneScreen(
                    onSettings = ::publish,
                    onSignIn = { publish(Session(name = "Ada", token = "sample-token")) },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        follow(intent)
    }

    // The pair check drives the app through these extras instead of taps.
    private fun follow(intent: Intent) {
        val units = Units.entries.firstOrNull { it.wire == intent.getStringExtra("units") }
        val accent = Accent.entries.firstOrNull { it.wire == intent.getStringExtra("accent") }
        if (units != null || accent != null) {
            publish(
                Phone.settings.copy(
                    units = units ?: Phone.settings.units,
                    accent = accent ?: Phone.settings.accent,
                ),
            )
        }
        intent.getStringExtra("signIn")?.let { publish(Session(name = it, token = "sample-token")) }
    }

    private fun publish(settings: SampleSettings) {
        Phone.settings = settings
        saved.edit().putString("units", settings.units.wire).putString("accent", settings.accent.wire).apply()
        send(Paths.SETTINGS, settings.toPayload())
    }

    private fun publish(session: Session) {
        Phone.session = session
        saved.edit().putString("name", session.name).putString("token", session.token).apply()
        send(Paths.SESSION, session.toPayload())
    }

    private fun send(path: String, payload: Map<String, Any?>) {
        lifecycleScope.launch {
            try {
                link.publish(path, payload)
                Log.i(TAG, "published $path: $payload")
            } catch (failure: PeerLinkException) {
                Log.w(TAG, "could not publish $path", failure)
            }
        }
    }
}

@Composable
private fun PhoneScreen(onSettings: (SampleSettings) -> Unit, onSignIn: () -> Unit) {
    val settings = Phone.settings
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Text("Settings", style = MaterialTheme.typography.headlineMedium)

        Text("Units", style = MaterialTheme.typography.titleMedium)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            Units.entries.forEachIndexed { index, units ->
                SegmentedButton(
                    selected = settings.units == units,
                    onClick = { onSettings(settings.copy(units = units)) },
                    shape = SegmentedButtonDefaults.itemShape(index, Units.entries.size),
                ) { Text(units.wire) }
            }
        }

        Text("Accent", style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Accent.entries.forEach { choice ->
                val ring = if (choice == settings.accent) 3.dp else 0.dp
                Column(
                    Modifier
                        .size(40.dp)
                        .border(ring, Color.Black, CircleShape)
                        .padding(5.dp)
                        .background(Color(choice.argb), CircleShape)
                        .clickable { onSettings(settings.copy(accent = choice)) },
                ) {}
            }
        }

        Text("Account", style = MaterialTheme.typography.titleMedium)
        val session = Phone.session
        if (session == null) {
            Button(onClick = onSignIn) { Text("Sign in") }
        } else {
            Text("${session.name} ✓")
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text("From your watch", style = MaterialTheme.typography.labelLarge)
                val workout = Phone.workout
                if (workout == null) {
                    Text("waiting for the watch…")
                } else {
                    Text("Workout", style = MaterialTheme.typography.titleLarge)
                    Text(workout.describe(settings.units))
                }
            }
        }
    }
}
