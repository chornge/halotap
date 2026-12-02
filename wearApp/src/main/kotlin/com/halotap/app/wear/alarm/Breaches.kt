package com.halotap.app.wear.alarm

import com.halotap.app.BreachReason
import kotlinx.coroutines.flow.Flow

/**
 * Everything the standby screen may do about a breach. An interface so UI tests can record
 * these calls, including the silent alert behind a duress disarm, without a real alarm firing.
 */
interface Breaches {

    /**
     * A deadline is pending, from a challenge or an interrupted hold; arrange for the breach to
     * happen even if this app does not.
     */
    fun challengeOpened(deadlineElapsedRealtime: Long)

    /**
     * The hold is unbroken: if this app stops without renewing the lease, breach at
     * [untilElapsedRealtime]. Replaced by [challengeOpened], or ended by [standDown].
     */
    fun holdLeased(untilElapsedRealtime: Long)

    /** The deadline last handed to [challengeOpened] and not stood down, or zero. */
    fun openDeadline(): Long

    /** The deadline of the last breach that was sent, or zero. */
    fun handledDeadline(): Long

    /** Disarmed, never challenged, or an interrupted hold resumed. Nothing should fire. */
    fun standDown()

    /** The user cleared an alert that had already been sent. */
    fun alertCleared()

    /** Breached while the app happened to be alive: a wrong code, or the duress code. */
    fun breachNow(reason: BreachReason)

    /** What the worker reported, for the alert screen. Null while it is still running. */
    fun summaries(): Flow<String?>
}
