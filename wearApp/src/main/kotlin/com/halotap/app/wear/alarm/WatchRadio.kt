package com.halotap.app.wear.alarm

import android.content.Context
import android.content.pm.PackageManager
import android.telephony.TelephonyManager

/**
 * Whether this watch can send a text itself: a cellular model with a SIM ready. Most Wear OS
 * watches are Bluetooth or Wi-Fi only, and an LTE one without an active line cannot text either.
 */
object WatchRadio {

    fun canText(context: Context): Boolean {
        if (!context.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)) return false
        val telephony = context.getSystemService(TelephonyManager::class.java) ?: return false
        return telephony.simState == TelephonyManager.SIM_STATE_READY
    }
}
