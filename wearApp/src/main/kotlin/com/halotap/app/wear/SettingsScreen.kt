package com.halotap.app.wear

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import com.halotap.app.CodeGate
import com.halotap.app.CodeGateResult
import com.halotap.app.DisarmSecret
import com.halotap.app.PinSetupFlow
import com.halotap.app.PinSetupState
import com.halotap.app.escalation.BreachReach
import com.halotap.app.settings.AlertRecord
import com.halotap.app.settings.HalotapSettings
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.delay

@Composable
fun SettingsScreen(
    settings: HalotapSettings,
    lastAlert: AlertRecord?,
    reach: List<BreachReach.Line>,
    codeGate: CodeGate,
    onSecretChanged: (DisarmSecret) -> Unit,
    onDuressChanged: (DisarmSecret?) -> Unit,
    onClose: () -> Unit,
) {
    var page by remember { mutableStateOf<Page>(Page.Overview) }

    BackHandler(enabled = page != Page.Overview) {
        page = when (val current = page) {
            is Page.Edit -> Page.Security(current.decoy)
            else -> Page.Overview
        }
    }

    MaterialTheme {
        Box(modifier = Modifier.fillMaxSize().background(Ink), contentAlignment = Alignment.Center) {
            when (val current = page) {
                Page.Overview -> Overview(
                    settings = settings,
                    reach = reach,
                    onSecurity = { page = Page.Gate },
                    onClose = onClose,
                )

                Page.Gate -> CurrentPinPane(
                    gate = codeGate,
                    onUnlocked = { result -> page = Page.Security(decoy = result == CodeGateResult.DECOY) },
                )

                // A decoy shows what a watch with no alert and no duress code would, and saves
                // nothing, so whoever forced the duress code learns nothing from it.
                is Page.Security -> Security(
                    lastAlert = lastAlert.takeUnless { current.decoy },
                    canSetDuress = settings.secret != null,
                    duressSet = settings.duressSecret != null && !current.decoy,
                    onChangePin = { page = Page.Edit(Editing.Pin, current.decoy) },
                    onEditDuress = { page = Page.Edit(Editing.Duress, current.decoy) },
                    onRemoveDuress = { onDuressChanged(null) },
                    onBack = { page = Page.Overview },
                )

                is Page.Edit -> Editor(
                    editing = current.editing,
                    // In a decoy, the code the person forcing it believes is the PIN.
                    secret = if (current.decoy) settings.duressSecret else settings.secret,
                    onSecretChanged = { if (!current.decoy) onSecretChanged(it) },
                    onDuressChanged = { if (!current.decoy) onDuressChanged(it) },
                    onDone = { page = Page.Security(current.decoy) },
                )
            }
        }
    }
}

@Composable
private fun Editor(
    editing: Editing,
    secret: DisarmSecret?,
    onSecretChanged: (DisarmSecret) -> Unit,
    onDuressChanged: (DisarmSecret?) -> Unit,
    onDone: () -> Unit,
) {
    when (editing) {
        Editing.Pin -> CodeEditor(
            flow = remember { PinSetupFlow(askForDuress = false) },
            firstCaption = "New PIN",
            onComplete = { done ->
                onSecretChanged(done.secret)
                onDone()
            },
        )

        Editing.Duress -> CodeEditor(
            flow = remember(secret) { PinSetupFlow(existingSecret = secret) },
            firstCaption = "New duress code",
            onComplete = { done ->
                onDuressChanged(done.duress)
                onDone()
            },
        )
    }
}

private sealed interface Page {
    data object Overview : Page
    data object Gate : Page
    data class Security(val decoy: Boolean) : Page
    data class Edit(val editing: Editing, val decoy: Boolean) : Page
}

private enum class Editing { Pin, Duress }

@Composable
private fun CurrentPinPane(gate: CodeGate, onUnlocked: (CodeGateResult) -> Unit) {
    var entry by remember { mutableStateOf("") }
    var wrong by remember { mutableStateOf(false) }
    var waitSeconds by remember { mutableIntStateOf(0) }

    LaunchedEffect(gate) {
        while (true) {
            val wait = gate.waitMillis(SystemClock.elapsedRealtime())
            waitSeconds = ((wait + MILLIS_PER_SECOND - 1) / MILLIS_PER_SECOND).toInt()
            delay(timeMillis = 200)
        }
    }

    PinKeypad(
        entry = entry,
        caption = when {
            waitSeconds > 0 -> "Wait ${waitSeconds}s"
            wrong -> "Wrong PIN"
            else -> "Current PIN"
        },
        captionTint = if (waitSeconds > 0 || wrong) Alert else Dim,
        onDigit = { digit ->
            // Swallowed, not queued: a code typed early would spend the next attempt.
            if (waitSeconds == 0) {
                entry += digit
                if (entry.length >= PIN_LENGTH) {
                    val result = gate.unlock(entry, SystemClock.elapsedRealtime())
                    entry = ""
                    wrong = result == CodeGateResult.REFUSED
                    if (!wrong) onUnlocked(result)
                }
            }
        },
        onBackspace = { entry = entry.dropLast(n = 1) },
    )
}

private const val MILLIS_PER_SECOND = 1_000L

@Composable
private fun Overview(
    settings: HalotapSettings,
    reach: List<BreachReach.Line>,
    onSecurity: () -> Unit,
    onClose: () -> Unit,
) {
    SettingsColumn(title = "Settings") {
        if (settings.contacts.isNotEmpty()) {
            Text(
                text = settings.contacts.joinToString(", ") { it.name },
                color = Dim,
                fontSize = 10.sp,
                textAlign = TextAlign.Center,
            )
        }

        reach.forEach { line ->
            Text(
                text = line.text,
                color = if (line.warning) Alert else Calm,
                fontSize = 10.sp,
                textAlign = TextAlign.Center,
            )
        }

        settings.alertMessage?.let { message ->
            Text(
                text = "\u201c$message\u201d",
                color = Dim,
                fontSize = 9.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 2.dp),
            )
        }

        SettingsButton(label = "Security", onClick = onSecurity)
        SettingsButton(label = "Done", onClick = onClose)

        Text(text = "Version ${BuildConfig.VERSION_NAME}", color = Dim, fontSize = 9.sp)
    }
}

/**
 * Behind the PIN, because the last alert and the duress rows would tell whoever forced a duress
 * disarm that it was one.
 */
@Composable
private fun Security(
    lastAlert: AlertRecord?,
    canSetDuress: Boolean,
    duressSet: Boolean,
    onChangePin: () -> Unit,
    onEditDuress: () -> Unit,
    onRemoveDuress: () -> Unit,
    onBack: () -> Unit,
) {
    SettingsColumn(title = "Security") {
        if (lastAlert != null) {
            Text(
                text = "Last alert ${formatWhen(lastAlert.occurredAtMillis)}",
                color = Alert,
                fontSize = 10.sp,
                textAlign = TextAlign.Center,
            )
            Text(
                text = lastAlert.detail.describe(),
                color = Dim,
                fontSize = 10.sp,
                textAlign = TextAlign.Center,
            )
        } else {
            Text(text = "No alerts yet", color = Dim, fontSize = 10.sp, textAlign = TextAlign.Center)
        }

        SettingsButton(label = "Change PIN", onClick = onChangePin)
        if (canSetDuress) {
            SettingsButton(
                label = if (duressSet) "Change duress" else "Set duress code",
                onClick = onEditDuress,
            )
        }
        if (duressSet) {
            SettingsButton(label = "Remove duress", onClick = onRemoveDuress)
        }
        SettingsButton(label = "Back", onClick = onBack)
    }
}

@Composable
private fun SettingsColumn(title: String, content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(title, color = Amber, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        content()
    }
}

@Composable
private fun CodeEditor(
    flow: PinSetupFlow,
    firstCaption: String,
    onComplete: (PinSetupState.Complete) -> Unit,
) {
    var state by remember(flow) { mutableStateOf(flow.state) }
    var entry by remember(flow) { mutableStateOf("") }

    PinKeypad(
        entry = entry,
        caption = caption(state, firstCaption),
        captionTint = if (isProblem(state)) Alert else Dim,
        onDigit = { digit ->
            entry += digit
            if (entry.length >= PIN_LENGTH) {
                val completed = entry
                entry = ""
                state = flow.submit(completed)
                (state as? PinSetupState.Complete)?.let(onComplete)
            }
        },
        onBackspace = { entry = entry.dropLast(n = 1) },
    )
}

private fun caption(state: PinSetupState, firstCaption: String): String = when (state) {
    is PinSetupState.ChoosePin ->
        if (state.afterMismatch) "Did not match. Start again" else firstCaption
    is PinSetupState.ConfirmPin -> "Enter it again"
    is PinSetupState.ChooseDuress ->
        if (state.sameAsPin) "Must differ from your PIN" else firstCaption
    else -> ""
}

private fun isProblem(state: PinSetupState): Boolean =
    (state as? PinSetupState.ChoosePin)?.afterMismatch == true ||
        (state as? PinSetupState.ChooseDuress)?.sameAsPin == true

@Composable
private fun SettingsButton(label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .background(color = Key, shape = CircleShape)
            .clickable(onClick = onClick)
            .padding(vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = label, color = Color.White, fontSize = 13.sp)
    }
}

private fun formatWhen(millis: Long): String =
    DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(millis))
