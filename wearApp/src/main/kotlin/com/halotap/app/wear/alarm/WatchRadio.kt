package com.halotap.app.wear.alarm

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.telephony.TelephonyManager

object WatchRadio {

    fun canText(context: Context): Boolean {
        if (!context.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)) return false
        if (context.checkSelfPermission(Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) {
            return false
        }
        val telephony = context.getSystemService(TelephonyManager::class.java) ?: return false
        // A radio is not enough: an LTE watch without an active line cannot text either.
        return telephony.simState == TelephonyManager.SIM_STATE_READY
    }
}
