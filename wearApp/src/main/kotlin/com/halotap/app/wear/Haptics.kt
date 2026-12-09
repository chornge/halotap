package com.halotap.app.wear

import android.content.Context
import android.os.VibrationEffect
import android.os.Vibrator

internal class Haptics(context: Context) {

    private val vibrator: Vibrator? = context.getSystemService(Vibrator::class.java)

    fun holdArmed() {
        vibrator?.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_HEAVY_CLICK))
    }

    fun wrongPin() {
        vibrator?.vibrate(VibrationEffect.createWaveform(WRONG_PIN_TIMINGS, NO_REPEAT))
    }

    private companion object {
        /** Two pulses 400 ms apart, as on Apple Watch. */
        val WRONG_PIN_TIMINGS = longArrayOf(0, 60, 340, 60)
        const val NO_REPEAT = -1
    }
}
