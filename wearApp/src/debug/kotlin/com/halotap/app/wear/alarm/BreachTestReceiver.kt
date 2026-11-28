package com.halotap.app.wear.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.halotap.app.BreachReason

/**
 * Lets `wear-pair-check.sh` raise a breach without a hold, which adb cannot do. It runs the real
 * escalation worker, so the check exercises the path a breach takes. In the debug source set, so
 * no release build contains it.
 *
 *   am broadcast -n com.halotap.app/com.halotap.app.wear.alarm.BreachTestReceiver
 */
class BreachTestReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        // Fresh each time, so no earlier check's breach is mistaken for this one.
        EscalationWorker.enqueue(context, BreachReason.DEADLINE_PASSED, token = System.nanoTime())
    }
}
