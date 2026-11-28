package com.halotap.app.sync

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.halotap.app.escalation.EmergencyContact
import com.halotap.app.escalation.HttpEscalationConfig
import com.halotap.app.settings.KeystoreSettingsStore

/**
 * Lets `wear-pair-check.sh` change the phone's settings and push them, which adb cannot do by
 * tapping the contact picker. In the debug source set, so no release build contains it.
 *
 *   am broadcast -n com.halotap.app/.sync.SyncTestReceiver --ei contacts 2 \
 *     --es message "..." --es webhook https://...
 *
 * Absent extras clear that setting, so each broadcast states the whole of what the phone holds.
 */
class SyncTestReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val store = KeystoreSettingsStore(context.applicationContext)
        val count = intent.getIntExtra("contacts", 0)
        store.saveContacts((1..count).map { EmergencyContact("Pair check $it", "+1202555010$it") })
        store.saveAlertMessage(intent.getStringExtra("message"))
        store.saveHttpConfig(intent.getStringExtra("webhook")?.let { HttpEscalationConfig.Webhook(it) })
        SettingsPublisher(context.applicationContext).publish(store.load(), System.currentTimeMillis())
    }
}
