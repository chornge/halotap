package com.halotap.app.wear.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.halotap.app.BreachReason

/**
 * Schedules the breach so it fires whether or not the app is still alive.
 *
 * `ELAPSED_REALTIME_WAKEUP` matches the session's monotonic clock, so changing the device time
 * cannot move the deadline. The deadline is too short for WorkManager, which only does the
 * sending afterwards.
 */
class BreachAlarms(private val context: Context) {

    fun schedule(deadlineElapsedRealtime: Long, reason: BreachReason) {
        alarmManager()?.let { manager ->
            val intent = pendingIntent(reason, deadlineElapsedRealtime)
            if (canScheduleExact(manager)) {
                manager.setExactAndAllowWhileIdle(
                    AlarmManager.ELAPSED_REALTIME_WAKEUP,
                    deadlineElapsedRealtime,
                    intent,
                )
            } else {
                // The usual path from API 34, where SCHEDULE_EXACT_ALARM is not pre-granted. It is
                // on time only because AlarmManager does not defer an inexact alarm under ten
                // seconds out; a longer deadline could be delayed by up to 75% of its length.
                manager.setAndAllowWhileIdle(
                    AlarmManager.ELAPSED_REALTIME_WAKEUP,
                    deadlineElapsedRealtime,
                    intent,
                )
            }
        }
    }

    /** Must be called on every path where a session stops being able to breach. */
    fun cancel() {
        alarmManager()?.cancel(pendingIntent(BreachReason.DEADLINE_PASSED, token = 0L))
    }

    fun canScheduleExact(): Boolean = alarmManager()?.let(::canScheduleExact) ?: false

    private fun canScheduleExact(manager: AlarmManager): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) manager.canScheduleExactAlarms() else true

    private fun alarmManager(): AlarmManager? =
        context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager

    // Constant request code so cancel() matches the alarm schedule() set, and a reschedule
    // replaces it rather than stacking a second one.
    private fun pendingIntent(reason: BreachReason, token: Long): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            Intent(context, BreachReceiver::class.java)
                .setAction(BreachReceiver.ACTION_BREACH)
                .putExtra(BreachReceiver.EXTRA_REASON, reason.name)
                .putExtra(BreachReceiver.EXTRA_TOKEN, token),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    private companion object {
        const val REQUEST_CODE = 0x4D57
    }
}
