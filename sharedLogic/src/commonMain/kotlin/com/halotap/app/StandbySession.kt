package com.halotap.app

import com.halotap.app.settings.InMemoryStandDownPenaltyStore
import com.halotap.app.settings.StandDownPenaltyStore

enum class BreachReason {
    /** The secret was entered wrongly until no attempts remained. */
    WRONG_SECRET,

    DEADLINE_PASSED,

    /** The duress code was entered: the user is being made to disarm. */
    DURESS,
}

sealed interface StandbyState {

    data object Idle : StandbyState

    /** The user is holding the screen. */
    data class Armed(val heldSinceMillis: Long) : StandbyState

    /** The hold ended and the secret is owed; at [deadlineMillis] silence alone breaches. */
    data class Challenge(val attemptsRemaining: Int, val deadlineMillis: Long) : StandbyState

    /** The caller should close the app. */
    data object Disarmed : StandbyState

    /** The caller should escalate. */
    data class Breached(val reason: BreachReason) : StandbyState
}

/**
 * The hold-to-arm, release-to-challenge state machine.
 *
 * Time is passed in (see [StandbySession.CLOCK_CONTRACT]) and the session performs no I/O;
 * acting on a breach is the caller's job.
 */
class StandbySession(
    private val secret: DisarmSecret,
    private val maxAttempts: Int = DEFAULT_MAX_ATTEMPTS,
    private val graceMillis: Long = DEFAULT_GRACE_MILLIS,
    /**
     * A code that shows the same "Disarmed" screen but escalates silently. Nothing in the UI
     * may ever distinguish it from a real disarm.
     */
    private val duressSecret: DisarmSecret? = null,
    /** Persisted outside the session so relaunching the app cannot reset the stand-down penalty. */
    private val penalties: StandDownPenaltyStore = InMemoryStandDownPenaltyStore(),
) {
    init {
        require(maxAttempts > 0) { "maxAttempts must be positive, was $maxAttempts" }
        require(graceMillis > 0) { "graceMillis must be positive, was $graceMillis" }
        require(duressSecret == null || !duressSecret.matches(secret.encoded)) {
            "The duress code must differ from the disarm code, or it can never be entered"
        }
    }

    var state: StandbyState = StandbyState.Idle
        private set

    /** No-op outside [StandbyState.Idle]. */
    fun hold(nowMillis: Long): StandbyState {
        if (state is StandbyState.Idle) {
            state = StandbyState.Armed(heldSinceMillis = nowMillis)
        }
        return state
    }

    /** No-op outside [StandbyState.Armed]. */
    fun release(nowMillis: Long): StandbyState {
        if (state is StandbyState.Armed) {
            state = StandbyState.Challenge(
                attemptsRemaining = maxAttempts,
                deadlineMillis = nowMillis + graceMillis,
            )
        }
        return state
    }

    /**
     * Offer a PIN, or a pattern encoded with [DisarmSecret.encodePatternEntry].
     *
     * A late entry breaches even when correct, since the alert may already have gone out. A
     * wrong entry that leaves an attempt restarts the deadline.
     */
    fun submit(entry: String, nowMillis: Long): StandbyState {
        val challenge = state as? StandbyState.Challenge ?: return state
        if (nowMillis >= challenge.deadlineMillis) {
            state = StandbyState.Breached(BreachReason.DEADLINE_PASSED)
            return state
        }
        state = when {
            secret.matches(entry) -> StandbyState.Disarmed
            // Before any wrong-code handling, so a duress entry looks identical to a correct one.
            duressSecret?.matches(entry) == true -> StandbyState.Breached(BreachReason.DURESS)
            challenge.attemptsRemaining <= 1 -> StandbyState.Breached(BreachReason.WRONG_SECRET)
            else -> StandbyState.Challenge(
                attemptsRemaining = challenge.attemptsRemaining - 1,
                deadlineMillis = nowMillis + graceMillis,
            )
        }
        return state
    }

    /** Call on a timer while challenging, so an unanswered challenge still breaches. */
    fun tick(nowMillis: Long): StandbyState {
        val challenge = state as? StandbyState.Challenge ?: return state
        if (nowMillis >= challenge.deadlineMillis) {
            state = StandbyState.Breached(BreachReason.DEADLINE_PASSED)
        }
        return state
    }

    /** How long the hold has lasted, or null when not holding. */
    fun heldDurationMillis(nowMillis: Long): Long? =
        (state as? StandbyState.Armed)?.let { nowMillis - it.heldSinceMillis }

    /**
     * Re-enter [StandbyState.Armed] from a marker that outlived the process. No-op outside
     * [StandbyState.Idle], so a stale marker cannot drag a session backwards.
     */
    fun restoreArmed(heldSinceMillis: Long): StandbyState {
        if (state is StandbyState.Idle) {
            state = StandbyState.Armed(heldSinceMillis = heldSinceMillis)
        }
        return state
    }

    /**
     * Time left to disarm. Zero outside a challenge or past the deadline; never more than the
     * full window, even if the clock jumps backwards.
     */
    fun remainingMillis(nowMillis: Long): Long {
        val challenge = state as? StandbyState.Challenge ?: return 0L
        return (challenge.deadlineMillis - nowMillis).coerceIn(0L, graceMillis)
    }

    /** [remainingMillis] as a fraction of the window: 1.0 when it opens or restarts, 0.0 at the end. */
    fun remainingFraction(nowMillis: Long): Double =
        remainingMillis(nowMillis).toDouble() / graceMillis

    /**
     * How long before another stand-down code will be considered; zero when it will.
     *
     * Doubles with each wrong code from [FIRST_STAND_DOWN_PENALTY_MILLIS] up to
     * [MAX_STAND_DOWN_PENALTY_MILLIS], so the alert record cannot be cleared by guessing.
     */
    fun standDownDelayMillis(nowMillis: Long): Long =
        (standDownReadyAt(penalties.loadReadyAtMillis(), nowMillis) - nowMillis)
            .coerceAtLeast(minimumValue = 0L)

    /**
     * Clear a breach and return to [StandbyState.Idle]. Does not un-send the alert.
     *
     * Only the real secret is accepted, never the duress code. There is deliberately no attempt
     * limit, only the growing delay, so the user cannot be locked out of their own watch.
     */
    fun clearBreach(entry: String, nowMillis: Long): StandbyState {
        if (state !is StandbyState.Breached || standDownDelayMillis(nowMillis) > 0) return state

        if (secret.matches(entry)) {
            penalties.save(failures = 0, readyAtMillis = 0L)
            state = StandbyState.Idle
            return state
        }

        val failures = penalties.loadFailures() + 1
        penalties.save(failures = failures, readyAtMillis = nowMillis + penaltyMillis(failures))
        return state
    }

    fun reset(): StandbyState {
        state = StandbyState.Idle
        return state
    }

    companion object {

        /**
         * What every `nowMillis` parameter in this module requires of its clock:
         *
         * 1. Monotonic and not user-settable, so changing the time cannot push a deadline out.
         * 2. Counting time the device spent asleep: a watch suspends seconds after the wrist drops.
         * 3. Resetting on reboot, which [isArmedMarkerUsable] and [standDownReadyAt] rely on.
         *
         * Use `SystemClock.elapsedRealtime()` on Android and `CLOCK_MONOTONIC_RAW`
         * (`mach_continuous_time()`) on watchOS. `uptimeMillis()`, `mach_absolute_time()` and
         * `DispatchTime` stop during sleep and must not be used.
         */
        const val CLOCK_CONTRACT: String =
            "monotonic, not user-settable, counts time spent asleep, resets on reboot"

        const val DEFAULT_MAX_ATTEMPTS: Int = 2
        const val DEFAULT_GRACE_MILLIS: Long = 10_000

        const val FIRST_STAND_DOWN_PENALTY_MILLIS: Long = 2_000

        /** At this ceiling, ten thousand four-digit guesses take about a week. */
        const val MAX_STAND_DOWN_PENALTY_MILLIS: Long = 60_000

        /** The wait after the [failures]th wrong code in a row. */
        fun penaltyMillis(failures: Int): Long {
            var penalty = FIRST_STAND_DOWN_PENALTY_MILLIS
            repeat(times = failures - 1) {
                penalty *= 2
                if (penalty >= MAX_STAND_DOWN_PENALTY_MILLIS) return MAX_STAND_DOWN_PENALTY_MILLIS
            }
            return penalty
        }

        /**
         * The stored stand-down deadline, or zero if it was written before a reboot.
         *
         * A value further ahead than the longest penalty can only be a previous boot's reading.
         * The failure count deliberately survives, so a reboot buys one attempt, not a fresh start.
         */
        fun standDownReadyAt(
            storedReadyAtMillis: Long,
            nowMillis: Long,
            maxPenaltyMillis: Long = MAX_STAND_DOWN_PENALTY_MILLIS,
        ): Long = if (storedReadyAtMillis - nowMillis > maxPenaltyMillis) 0L else storedReadyAtMillis

        /** Bounded so an app reopened long after a walk does not challenge for it. */
        const val MAX_RESTORE_AGE_MILLIS: Long = 60 * 60 * 1000

        /**
         * Whether a persisted armed marker should be trusted. Both arguments come from the
         * [CLOCK_CONTRACT] clock, so a saved value in the future means the device rebooted.
         */
        fun isArmedMarkerUsable(
            savedSinceMillis: Long,
            nowMillis: Long,
            maxAgeMillis: Long = MAX_RESTORE_AGE_MILLIS,
        ): Boolean = when {
            savedSinceMillis > nowMillis -> false
            nowMillis - savedSinceMillis > maxAgeMillis -> false
            else -> true
        }
    }
}
