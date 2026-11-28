package com.halotap.app.wear

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager

/**
 * Charge left, for a warning only: low battery must never block arming, since that would lock
 * the user out exactly when they need the app.
 */
fun batteryPercent(context: Context): Int? {
    // The sticky ACTION_BATTERY_CHANGED broadcast first: unlike BATTERY_PROPERTY_CAPACITY it
    // honours `dumpsys battery set level`, so the warning can be exercised on an emulator.
    val status = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    val level = status?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
    val scale = status?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
    if (level >= 0 && scale > 0) return level * PERCENT / scale

    return context.getSystemService(BatteryManager::class.java)
        ?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        ?.takeIf { it in 0..PERCENT }
}

private const val PERCENT = 100

const val LOW_BATTERY_PERCENT: Int = 15
