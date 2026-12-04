package com.halotap.app.wear.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.halotap.app.BreachReason

class BreachTestReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.getBooleanExtra(EXTRA_DISARM, false)) {
            BreachCoordinator(context).standDown()
            return
        }
        val token = System.nanoTime()
        BreachTokens(context).open(token)
        EscalationWorker.enqueue(context, BreachReason.DEADLINE_PASSED, token)
    }

    private companion object {
        const val EXTRA_DISARM = "disarm"
    }
}
