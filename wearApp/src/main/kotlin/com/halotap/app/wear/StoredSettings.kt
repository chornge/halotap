package com.halotap.app.wear

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import com.halotap.app.settings.HalotapSettings
import com.halotap.app.settings.KeystoreSettingsStore

@Composable
internal fun rememberStoredSettings(store: KeystoreSettingsStore): MutableState<HalotapSettings> {
    val settings = remember(store) { mutableStateOf(store.load()) }
    LaunchedEffect(store) {
        store.changes.collect { settings.value = store.load() }
    }
    return settings
}
