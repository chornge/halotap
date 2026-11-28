package com.halotap.app

/**
 * What the screen shows. Deliberately coarser than [StandbyState]: the state machine
 * distinguishes a duress breach; the screen must not.
 */
enum class StandbyAppearance {
    HOLD,
    ARMED,
    CHALLENGE,

    /** A real disarm or a duress breach; from the outside these must be identical. */
    DISARMED,

    ALERT,
}

/**
 * [BreachReason.DURESS] maps to [StandbyAppearance.DISARMED] on purpose: nothing may let an
 * onlooker tell the two apart, not a screen, a colour, or a delay.
 */
fun StandbyState.appearance(): StandbyAppearance = when (this) {
    is StandbyState.Idle -> StandbyAppearance.HOLD
    is StandbyState.Armed -> StandbyAppearance.ARMED
    is StandbyState.Challenge -> StandbyAppearance.CHALLENGE
    is StandbyState.Disarmed -> StandbyAppearance.DISARMED
    is StandbyState.Breached ->
        if (reason == BreachReason.DURESS) StandbyAppearance.DISARMED else StandbyAppearance.ALERT
}

/** True only for a genuine disarm: a duress breach looks the same but must not cancel its escalation. */
fun StandbyState.shouldStandDown(): Boolean = this is StandbyState.Disarmed
