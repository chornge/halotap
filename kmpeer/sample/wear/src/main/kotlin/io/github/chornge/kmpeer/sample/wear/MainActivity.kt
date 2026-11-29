package io.github.chornge.kmpeer.sample.wear

import android.content.Intent
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.lifecycleScope
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import io.github.chornge.kmpeer.DataLayerLink
import io.github.chornge.kmpeer.PeerLinkException
import io.github.chornge.kmpeer.sample.Paths
import io.github.chornge.kmpeer.sample.SampleSettings
import io.github.chornge.kmpeer.sample.Session
import io.github.chornge.kmpeer.sample.Workout
import kotlinx.coroutines.launch

// Written from kmpeer's thread as well as the UI's, which Compose state allows.
internal object Watch {
    var settings by mutableStateOf(SampleSettings())
    var session by mutableStateOf<Session?>(null)
    var finished by mutableStateOf<Workout?>(null)

    fun take(path: String, payload: Map<String, Any?>) {
        when (path) {
            Paths.SETTINGS -> settings = SampleSettings.from(payload).also {
                Log.i(TAG, "received $path: units=${it.units.wire} accent=${it.accent.wire}")
            }
            Paths.SESSION -> session = Session.from(payload).also {
                Log.i(TAG, "received $path: ${it?.name ?: "signed out"}")
            }
        }
    }
}

class MainActivity : ComponentActivity() {

    private val link by lazy { DataLayerLink(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lifecycleScope.launch {
            try {
                listOf(Paths.SETTINGS, Paths.SESSION).forEach { path ->
                    link.received(path).firstOrNull()?.let { Watch.take(path, it) }
                }
            } catch (failure: PeerLinkException) {
                Log.w(TAG, "could not catch up", failure)
            }
        }
        follow(intent)
        setContent { MaterialTheme { WatchScreen(onFinish = ::finishWorkout) } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        follow(intent)
    }

    // The pair check drives the app through this extra instead of a tap.
    private fun follow(intent: Intent) {
        if (intent.getBooleanExtra("finish", false)) finishWorkout(Workout(minutes = 32, kilometers = 5.15))
    }

    private fun finishWorkout(workout: Workout) {
        Watch.finished = workout
        lifecycleScope.launch {
            try {
                link.publish(Paths.WORKOUT, workout.toPayload())
                Log.i(TAG, "published ${Paths.WORKOUT}: ${workout.minutes} min")
            } catch (failure: PeerLinkException) {
                Log.w(TAG, "could not publish ${Paths.WORKOUT}", failure)
            }
        }
    }
}

@Composable
private fun WatchScreen(onFinish: (Workout) -> Unit) {
    val accent = Color(Watch.settings.accent.argb)
    Column(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val finished = Watch.finished
        if (finished == null) {
            Button(
                onClick = { onFinish(Workout(minutes = 32, kilometers = 5.15)) },
                colors = ButtonDefaults.buttonColors(containerColor = accent),
            ) { Text("Finish workout") }
        } else {
            Text("Workout done", color = accent)
            Text(finished.describe(Watch.settings.units), style = MaterialTheme.typography.titleMedium)
        }
        Text(Watch.session?.let { "✓ Signed in · ${it.name}" } ?: "Not signed in")
    }
}
