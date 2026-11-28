package com.halotap.app.wear.alarm

import com.halotap.app.BreachReason
import kotlinx.coroutines.flow.Flow

/**
 * Everything the standby screen may do about a breach. An interface so UI tests can record
 * these calls, including the silent alert behind a duress disarm, without a real alarm firing.
 */
interface Breaches {

    /** A challenge has opened; arrange for the breach to happen even if this app does not. */
    fun challengeOpened(deadlineElapsedRealtime: Long)

    /** Disarmed, or never challenged. Nothing should fire. */
    fun standDown()

    /** The user cleared an alert that had already been sent. */
    fun alertCleared()

    /** Breached while the app happened to be alive: a wrong code, or the duress code. */
    fun breachNow(reason: BreachReason)

    /** What the worker reported, for the alert screen. Null while it is still running. */
    fun summaries(): Flow<String?>
}
