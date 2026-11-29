package com.halotap.app.wear.sync

import android.content.Context
import android.util.Log
import com.halotap.app.escalation.PhoneRelay
import com.halotap.app.wear.alarm.RelayResults

object RelayResultArrival {

    fun apply(context: Context, payload: Map<String, Any?>) {
        val result = PhoneRelay.decodeResult(payload)
        if (result == null) {
            Log.w(TAG, "phone's breach result refused: unreadable payload")
            return
        }
        RelayResults(context).save(result)
        Log.i(TAG, "phone's breach result: ${result.outcome.name.lowercase()}")
    }

    private const val TAG = "HalotapRelay"
}
