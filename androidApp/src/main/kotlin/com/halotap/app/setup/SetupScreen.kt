package com.halotap.app.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.halotap.app.DisarmSecret
import com.halotap.app.BreachReason
import com.halotap.app.escalation.BreachMessages
import com.halotap.app.escalation.ChannelForm
import com.halotap.app.escalation.ChannelFormResult
import com.halotap.app.escalation.ChannelKind
import com.halotap.app.escalation.EmergencyContact
import com.halotap.app.escalation.HttpEscalationConfig
import com.halotap.app.settings.HalotapSettings
import com.halotap.app.settings.SettingsStore

/**
 * Onboarding, on the phone because neither watch can do it.
 *
 * Wear OS has no contact picker and watchOS ships no ContactsUI, so choosing who to alert has
 * to happen here. Every change is written through immediately rather than behind a Save
 * button: there is no half-configured state worth modelling, and a user who sets a PIN and
 * closes the app should not find it unset.
 */
@Composable
fun SetupScreen(
    store: SettingsStore,
    onPickContact: () -> Unit,
    settings: HalotapSettings,
    onSettingsChanged: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            // enableEdgeToEdge draws under the status and navigation bars, so without this
            // the heading sits behind the clock.
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(all = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Halotap setup", style = MaterialTheme.typography.headlineSmall)

        if (!settings.canEscalate) {
            Text(
                "No one will be alerted yet. Add a contact, or an alert endpoint below.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }

        PinCard(settings = settings, store = store, onChanged = onSettingsChanged)
        ContactsCard(
            contacts = settings.contacts,
            onAdd = onPickContact,
            onRemove = { contact ->
                store.saveContacts(settings.contacts - contact)
                onSettingsChanged()
            },
        )
        AlertMessageCard(settings = settings, store = store, onChanged = onSettingsChanged)
        EndpointCard(settings = settings, store = store, onChanged = onSettingsChanged)
    }
}

/**
 * What the contacts are actually told.
 *
 * Here rather than on Wear OS for the same reason the contacts are: this is prose, and a watch
 * has no sensible way to enter a sentence. The phone stays the only writer, so the field has no
 * second owner to disagree with, and it reaches the watch over the usual settings push. Apple
 * Watch edits its own copy, in its own settings screen; its iPhone app leaves the message alone.
 *
 * The preview is not decoration. The default wording is deliberately clinical and a user
 * replacing it is the point of the feature, but a duress breach appends its warning whatever
 * they wrote, and that must be visible before it is sent rather than discovered afterwards.
 */
@Composable
private fun AlertMessageCard(
    settings: HalotapSettings,
    store: SettingsStore,
    onChanged: () -> Unit,
) {
    // Keyed on the stored value so a change arriving from elsewhere is picked up rather than
    // leaving a stale draft on screen.
    var draft by remember(settings.alertMessage) {
        mutableStateOf(settings.alertMessage.orEmpty())
    }
    val saved = BreachMessages.sanitize(draft) == settings.alertMessage

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Alert message", style = MaterialTheme.typography.titleMedium)
            Text(
                "What your contacts receive. Leave it empty to use the built-in wording. " +
                    "Say the things the app cannot know: your name, where you usually walk, " +
                    "who to call first.",
                style = MaterialTheme.typography.bodySmall,
            )
            OutlinedTextField(
                value = draft,
                // Capped here as well as on save, so the counter can never show an over-length
                // number the user is then silently trimmed down from.
                onValueChange = { draft = it.take(BreachMessages.MAX_CUSTOM_LENGTH) },
                label = { Text("Your message") },
                minLines = 3,
                supportingText = {
                    Text("${draft.length} / ${BreachMessages.MAX_CUSTOM_LENGTH}")
                },
                modifier = Modifier.fillMaxWidth(),
            )

            HorizontalDivider()
            Text("What gets sent", style = MaterialTheme.typography.labelLarge)
            val preview = BreachMessages.sanitize(draft)
            listOf(
                "If the code is wrong" to BreachReason.WRONG_SECRET,
                "If no code is entered in time" to BreachReason.DEADLINE_PASSED,
                "If the duress code is entered" to BreachReason.DURESS,
            ).forEach { (label, reason) ->
                Text(label, style = MaterialTheme.typography.labelSmall)
                Text(
                    BreachMessages.forBreach(reason, preview),
                    style = MaterialTheme.typography.bodySmall,
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Button(
                    onClick = {
                        store.saveAlertMessage(BreachMessages.sanitize(draft))
                        onChanged()
                    },
                    enabled = !saved,
                ) { Text("Save message") }
                TextButton(
                    onClick = {
                        draft = ""
                        store.saveAlertMessage(null)
                        onChanged()
                    },
                    enabled = settings.alertMessage != null,
                ) { Text("Use default") }
            }
        }
    }
}

@Composable
private fun PinCard(settings: HalotapSettings, store: SettingsStore, onChanged: () -> Unit) {
    var entry by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Disarm PIN", style = MaterialTheme.typography.titleMedium)
            Text(
                if (settings.isConfigured) "A PIN is set." else "No PIN set. The watch cannot arm.",
                style = MaterialTheme.typography.bodySmall,
            )
            OutlinedTextField(
                value = entry,
                onValueChange = { entry = it.filter(Char::isDigit); error = null },
                label = { Text("New PIN") },
                singleLine = true,
                isError = error != null,
                supportingText = error?.let { { Text(it) } },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                modifier = Modifier.fillMaxWidth(),
            )
            Button(
                onClick = {
                    // DisarmSecret validates length and content, so the UI does not restate
                    // the rules and cannot drift from them.
                    runCatching { DisarmSecret.ofPin(entry) }
                        .onSuccess {
                            store.saveSecret(it)
                            entry = ""
                            onChanged()
                        }
                        .onFailure { error = it.message }
                },
                enabled = entry.isNotEmpty(),
            ) { Text("Save PIN") }
        }
    }
}

@Composable
private fun ContactsCard(
    contacts: List<EmergencyContact>,
    onAdd: () -> Unit,
    onRemove: (EmergencyContact) -> Unit,
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Emergency contacts", style = MaterialTheme.typography.titleMedium)
            if (contacts.isEmpty()) {
                Text("None yet.", style = MaterialTheme.typography.bodySmall)
            }
            contacts.forEach { contact ->
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(contact.name, style = MaterialTheme.typography.bodyMedium)
                        Text(contact.phoneNumber, style = MaterialTheme.typography.bodySmall)
                    }
                    TextButton(onClick = { onRemove(contact) }) { Text("Remove") }
                }
                HorizontalDivider()
            }
            Button(onClick = onAdd) { Text("Add contact") }
        }
    }
}

@Composable
private fun EndpointCard(settings: HalotapSettings, store: SettingsStore, onChanged: () -> Unit) {
    val current = settings.http
    var kind by remember(current) {
        mutableStateOf(
            when (current) {
                null -> EndpointKind.NONE
                is HttpEscalationConfig.Webhook -> EndpointKind.WEBHOOK
                is HttpEscalationConfig.Twilio -> EndpointKind.TWILIO
            },
        )
    }
    var url by remember(current) {
        mutableStateOf((current as? HttpEscalationConfig.Webhook)?.url.orEmpty())
    }
    var sid by remember(current) {
        mutableStateOf((current as? HttpEscalationConfig.Twilio)?.accountSid.orEmpty())
    }
    var token by remember(current) {
        mutableStateOf((current as? HttpEscalationConfig.Twilio)?.authToken.orEmpty())
    }
    var from by remember(current) {
        mutableStateOf((current as? HttpEscalationConfig.Twilio)?.fromNumber.orEmpty())
    }
    var error by remember { mutableStateOf<String?>(null) }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Your own alert endpoint", style = MaterialTheme.typography.titleMedium)
            Text(
                "Optional, and added alongside the watch's own alarm rather than replacing it. " +
                    "On Apple Watch this is the only way to reach more than one person.",
                style = MaterialTheme.typography.bodySmall,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                EndpointKind.entries.forEach { option ->
                    FilterChip(
                        selected = kind == option,
                        onClick = { kind = option; error = null },
                        label = { Text(option.label) },
                    )
                }
            }
            when (kind) {
                EndpointKind.NONE -> Unit
                EndpointKind.WEBHOOK -> OutlinedTextField(
                    value = url,
                    onValueChange = { url = it; error = null },
                    label = { Text("HTTPS URL") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                EndpointKind.TWILIO -> {
                    OutlinedTextField(
                        value = sid,
                        onValueChange = { sid = it; error = null },
                        label = { Text("Account SID") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = token,
                        onValueChange = { token = it; error = null },
                        label = { Text("Auth token") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = from,
                        onValueChange = { from = it; error = null },
                        label = { Text("From number") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            error?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            Button(
                onClick = {
                    // The same rules the iPhone applies, from one place in sharedLogic.
                    when (val result = ChannelForm.parse(kind.channel, url, sid, token, from)) {
                        is ChannelFormResult.Valid -> {
                            store.saveHttpConfig(result.config); error = null; onChanged()
                        }
                        is ChannelFormResult.Invalid -> error = result.reason
                    }
                },
            ) { Text("Save endpoint") }
        }
    }
}

private enum class EndpointKind(val label: String, val channel: ChannelKind) {
    NONE("None", ChannelKind.NONE),
    WEBHOOK("Webhook", ChannelKind.WEBHOOK),
    TWILIO("Twilio", ChannelKind.TWILIO),
}
