package com.halotap.app.wear.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.halotap.app.BreachReason

class BreachTestReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        EscalationWorker.enqueue(context, BreachReason.DEADLINE_PASSED, token = System.nanoTime())
    }
}
