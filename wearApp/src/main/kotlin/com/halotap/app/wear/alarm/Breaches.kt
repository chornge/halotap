package com.halotap.app.wear.alarm

import com.halotap.app.BreachReason
import kotlinx.coroutines.flow.Flow

/**
 * Everything the standby screen is allowed to do about a breach.
 *
 * [BreachCoordinator] is the only implementation that ships. This exists so the screen can be
 * driven in a UI test without an AlarmManager or a WorkManager behind it: the real coordinator
 * schedules an exact alarm and enqueues work, and a test that armed the watch would either
 * have to let that alarm fire -- which ends in a real escalation attempt -- or assert nothing
 * about it at all.
 *
 * That second option is the one that matters. The duress code is supposed to draw an ordinary
 * "Disarmed" screen while alerting silently, so a test of how it *looks* proves nothing unless
 * it can also see that the alert was raised. Recording these five calls is what makes the two
 * halves of that invariant checkable together, and it is exactly the pair that came apart on
 * watchOS: a convincing disarm, and nothing sent.
 *
 * Five methods, not the coordinator's whole surface. What the screen cannot say, it cannot get
 * wrong.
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
