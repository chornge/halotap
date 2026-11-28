package com.halotap.app.wear.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.halotap.app.BreachReason

/**
 * Hands the breach to WorkManager rather than sending here: a receiver may be killed after
 * about ten seconds, and the send needs retries that outlive the process.
 */
class BreachReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_BREACH) return

        val reason = intent.getStringExtra(EXTRA_REASON)
            ?.let { name -> BreachReason.entries.firstOrNull { it.name == name } }
            ?: BreachReason.DEADLINE_PASSED

        EscalationWorker.enqueue(context, reason, intent.getLongExtra(EXTRA_TOKEN, 0L))
    }

    companion object {
        const val ACTION_BREACH = "com.halotap.app.wear.BREACH"
        const val EXTRA_REASON = "reason"
        const val EXTRA_TOKEN = "token"
    }
}
