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
import com.halotap.app.DisarmSecret
import com.halotap.app.PinSetupFlow
import com.halotap.app.PinSetupState
import com.halotap.app.settings.AlertRecord
import com.halotap.app.settings.HalotapSettings
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.delay

/** Contacts and the alert message are read-only here; the phone sets them. */
@Composable
fun SettingsScreen(
    settings: HalotapSettings,
    lastAlert: AlertRecord?,
    codeGate: CodeGate,
    onSecretChanged: (DisarmSecret) -> Unit,
    onDuressChanged: (DisarmSecret?) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var editing by remember { mutableStateOf<Editing?>(null) }
    var unlocked by remember { mutableStateOf(false) }

    fun start(edit: Editing) {
        editing = edit
        unlocked = false
    }

    BackHandler(enabled = editing != null) { editing = null }

    MaterialTheme {
        Box(modifier = modifier.fillMaxSize().background(Ink), contentAlignment = Alignment.Center) {
            when (val current = editing) {
                null -> Overview(
                    settings = settings,
                    lastAlert = lastAlert,
                    onChangePin = { start(Editing.Pin) },
                    onEditDuress = { secret -> start(Editing.Duress(secret)) },
                    onRemoveDuress = { start(Editing.RemoveDuress) },
                    onClose = onClose,
                )

                // Every change to a code is made by someone who knows the current PIN.
                else -> if (!unlocked) {
                    CurrentPinPane(
                        gate = codeGate,
                        onUnlocked = {
                            if (current is Editing.RemoveDuress) {
                                onDuressChanged(null)
                                editing = null
                            } else {
                                unlocked = true
                            }
                        },
                    )
                } else {
                    Editor(current, onSecretChanged, onDuressChanged, onDone = { editing = null })
                }
            }
        }
    }
}

@Composable
private fun Editor(
    current: Editing,
    onSecretChanged: (DisarmSecret) -> Unit,
    onDuressChanged: (DisarmSecret?) -> Unit,
    onDone: () -> Unit,
) {
    when (current) {
        is Editing.Pin -> CodeEditor(
            flow = remember { PinSetupFlow(askForDuress = false) },
            firstCaption = "New PIN",
            onComplete = { done ->
                onSecretChanged(done.secret)
                onDone()
            },
        )

        is Editing.Duress -> CodeEditor(
            flow = remember(current.secret) {
                PinSetupFlow(existingSecret = current.secret)
            },
            firstCaption = "New duress code",
            onComplete = { done ->
                onDuressChanged(done.duress)
                onDone()
            },
        )

        // Removing needs no editor: it is done the moment the current PIN is entered.
        is Editing.RemoveDuress -> Unit
    }
}

private sealed interface Editing {
    data object Pin : Editing
    data class Duress(val secret: DisarmSecret) : Editing
    data object RemoveDuress : Editing
}

/** Mirrors the alert screen's stand-down entry, wait included, since both spend one penalty. */
@Composable
private fun CurrentPinPane(gate: CodeGate, onUnlocked: () -> Unit) {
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
            // Swallowed during the wait, so a code typed early cannot spend the next attempt.
            if (waitSeconds == 0) {
                entry += digit
                if (entry.length >= PIN_LENGTH) {
                    val opened = gate.unlock(entry, SystemClock.elapsedRealtime())
                    entry = ""
                    wrong = !opened
                    if (opened) onUnlocked()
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
    lastAlert: AlertRecord?,
    onChangePin: () -> Unit,
    onEditDuress: (DisarmSecret) -> Unit,
    onRemoveDuress: () -> Unit,
    onClose: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text("Settings", color = Amber, fontSize = 18.sp, fontWeight = FontWeight.Bold)

        if (settings.contacts.isEmpty()) {
            Text(
                text = "No one will be alerted. Add contacts on your phone.",
                color = Alert,
                fontSize = 10.sp,
                textAlign = TextAlign.Center,
            )
        } else {
            Text(
                text = settings.contacts.joinToString(", ") { it.name },
                color = Dim,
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
        }

        SettingsButton(label = "Change PIN", onClick = onChangePin)

        settings.secret?.let { secret ->
            SettingsButton(
                label = if (settings.duressSecret == null) "Set duress code" else "Change duress",
                onClick = { onEditDuress(secret) },
            )
        }
        if (settings.duressSecret != null) {
            SettingsButton(label = "Remove duress", onClick = onRemoveDuress)
        }

        SettingsButton(label = "Done", onClick = onClose)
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
