package com.halotap.app.wear

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import com.halotap.app.DisarmSecret
import com.halotap.app.StandbySession
import com.halotap.app.StandbyAppearance
import com.halotap.app.StandbyState
import com.halotap.app.appearance
import com.halotap.app.shouldStandDown
import com.halotap.app.settings.ArmedMarkerStore
import com.halotap.app.settings.StandDownPenaltyStore
import com.halotap.app.wear.alarm.Breaches
import kotlinx.coroutines.delay

/**
 * Time comes from [SystemClock.elapsedRealtime], not the wall clock, so changing the watch's
 * time cannot push the challenge deadline out.
 */
@Composable
fun StandbyScreen(
    secret: DisarmSecret,
    duressSecret: DisarmSecret?,
    breaches: Breaches,
    armedMarkers: ArmedMarkerStore,
    standDownPenalties: StandDownPenaltyStore,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val session = remember(secret, duressSecret) {
        StandbySession(
            secret = secret,
            duressSecret = duressSecret,
            // Persisted, so force-quitting cannot reset the stand-down attempts.
            penalties = standDownPenalties,
        )
    }

    // Restores an armed hold after the activity is recreated (e.g. by an incoming call),
    // before the first frame so HOLD never flashes.
    var state by remember(session) { mutableStateOf(restore(session, armedMarkers, breaches)) }
    var entry by remember { mutableStateOf("") }
    val summary by breaches.summaries().collectAsState(initial = null)

    val context = LocalContext.current
    val haptics = remember { Haptics(context) }
    val lowBattery = remember { batteryPercent(context)?.takeIf { it <= LOW_BATTERY_PERCENT } }

    // Nothing else advances a pending deadline, so it needs its own tick. Keyed on the deadline,
    // so a wrong PIN's fresh one is handed over too.
    val deadline = state.pendingDeadline()
    LaunchedEffect(deadline) {
        if (deadline != null) {
            // First, so the breach happens even if this process dies.
            breaches.challengeOpened(deadline)
            while (session.deadlineMillis() == deadline) {
                delay(timeMillis = 250)
                state = session.tick(SystemClock.elapsedRealtime())
            }
            if (session.state !is StandbyState.Armed) armedMarkers.save(sinceMillis = null)
        }
    }

    HoldLease(session, state, breaches)
    HoldPulse(state, haptics)

    // Done here, not in the effect above: the activity may be on its way out, and the deadline
    // must reach the system before it goes.
    fun interrupt() {
        state = session.interrupt(SystemClock.elapsedRealtime())
        state.pendingDeadline()?.let { breaches.challengeOpened(it) }
    }

    // A backstop for a teardown that cancels the gesture before it can report the interruption.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { interrupt() }

    // Keyed on appearance so a duress breach clears exactly as a real disarm does. standDown()
    // is gated on the state, not the appearance: calling it for duress would cancel the
    // escalation that was just started.
    LaunchedEffect(state) {
        if (state.appearance() == StandbyAppearance.DISARMED) {
            if (state.shouldStandDown()) breaches.standDown()
            delay(timeMillis = 600)
            entry = ""
            armedMarkers.save(sinceMillis = null)
            state = session.reset()
        }
    }

    // Keyed on the state object so this fires once per breach; firing twice would
    // double-text the contacts.
    val breached = state as? StandbyState.Breached
    LaunchedEffect(breached) {
        if (breached != null) {
            // Sends wrong-code and duress breaches; for a deadline breach the alarm's work
            // already holds the unique name, so this is a no-op.
            breaches.breachNow(breached.reason)
        }
    }

    MaterialTheme {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(Ink),
            contentAlignment = Alignment.Center,
        ) {
            // Switched on appearance, not state: a duress breach must be drawn exactly as a
            // real disarm, so an onlooker cannot tell them apart.
            when (state.appearance()) {
                StandbyAppearance.HOLD, StandbyAppearance.ARMED -> HoldPad(
                    armed = state.appearance() == StandbyAppearance.ARMED,
                    onOpenSettings = onOpenSettings.takeIf {
                        // Only while idle: armed, a stray tap must never open a menu.
                        state.appearance() == StandbyAppearance.HOLD
                    },
                    lowBatteryPercent = lowBattery,
                    interruptedDeadline = (state as? StandbyState.Armed)?.deadlineMillis,
                    onHold = {
                        val resuming = state.pendingDeadline() != null
                        state = session.hold(SystemClock.elapsedRealtime())
                        (state as? StandbyState.Armed)?.let {
                            armedMarkers.save(it.heldSinceMillis)
                            if (resuming) breaches.standDown()
                        }
                    },
                    onRelease = {
                        state = session.release(SystemClock.elapsedRealtime())
                        // A leftover marker would re-arm the app on the next launch.
                        if (state !is StandbyState.Armed) armedMarkers.save(sinceMillis = null)
                    },
                    onInterrupt = ::interrupt,
                )

                StandbyAppearance.CHALLENGE -> {
                    val challengeNow = state as StandbyState.Challenge
                    ChallengePane(
                        attemptsRemaining = challengeNow.attemptsRemaining,
                        deadlineMillis = challengeNow.deadlineMillis,
                        remainingMillis = {
                            session.remainingMillis(SystemClock.elapsedRealtime())
                        },
                        remainingFraction = {
                            session.remainingFraction(SystemClock.elapsedRealtime()).toFloat()
                        },
                        entry = entry,
                        onDigit = { digit ->
                            entry += digit
                            if (entry.length >= PIN_LENGTH) {
                                state = session.submit(entry, SystemClock.elapsedRealtime())
                                entry = ""
                                if (state is StandbyState.Challenge) haptics.wrongPin()
                            }
                        },
                        onBackspace = { entry = entry.dropLast(n = 1) },
                    )
                }

                StandbyAppearance.DISARMED -> Banner(
                    headline = "Disarmed",
                    detail = "Stay safe",
                    tint = Calm,
                )

                StandbyAppearance.ALERT -> AlertPane(
                    detail = summary.describe(),
                    waitMillis = { session.standDownDelayMillis(SystemClock.elapsedRealtime()) },
                    onEnterPin = { pin ->
                        state = session.clearBreach(pin, SystemClock.elapsedRealtime())
                        val cleared = state !is StandbyState.Breached
                        if (cleared) {
                            breaches.alertCleared()
                            armedMarkers.save(sinceMillis = null)
                        } else {
                            haptics.wrongPin()
                        }
                        cleared
                    },
                )
            }
        }
    }
}

/** Keeps the system holding a deadline while the hold is unbroken, renewed until it ends. */
@Composable
private fun HoldLease(session: StandbySession, state: StandbyState, breaches: Breaches) {
    val holding = state is StandbyState.Armed && state.deadlineMillis == null
    LaunchedEffect(holding, session) {
        while (holding) {
            session.holdLeaseMillis(SystemClock.elapsedRealtime())?.let(breaches::holdLeased)
            delay(StandbySession.HOLD_LEASE_RENEW_MILLIS)
        }
    }
}

@Composable
private fun HoldPulse(state: StandbyState, haptics: Haptics) {
    val holding = state is StandbyState.Armed && state.deadlineMillis == null
    LaunchedEffect(holding) {
        while (holding) {
            haptics.holdArmed()
            delay(StandbySession.HOLD_PULSE_MILLIS)
        }
    }
}

/** The countdown bar is animated for display only; the session alone decides the deadline. */
@Composable
private fun ChallengePane(
    attemptsRemaining: Int,
    deadlineMillis: Long,
    remainingMillis: () -> Long,
    remainingFraction: () -> Float,
    entry: String,
    onDigit: (Char) -> Unit,
    onBackspace: () -> Unit,
) {
    // Keyed on the deadline, so a fresh deadline after a wrong entry refills the bar.
    val drain = remember(deadlineMillis) { Animatable(initialValue = remainingFraction()) }
    LaunchedEffect(deadlineMillis) {
        drain.animateTo(
            targetValue = 0f,
            animationSpec = tween(
                durationMillis = remainingMillis().toInt().coerceAtLeast(minimumValue = 1),
                easing = LinearEasing,
            ),
        )
    }

    PinKeypad(
        entry = entry,
        caption = if (attemptsRemaining > 1) "$attemptsRemaining tries left" else "Last try",
        captionTint = if (attemptsRemaining > 1) Dim else Alert,
        remainingFraction = drain.value,
        onDigit = onDigit,
        onBackspace = onBackspace,
    )
}

@Composable
private fun AlertPane(
    detail: String,
    waitMillis: () -> Long,
    onEnterPin: (String) -> Boolean,
) {
    var clearing by remember { mutableStateOf(false) }
    var entry by remember { mutableStateOf("") }
    var waitSeconds by remember { mutableIntStateOf(0) }

    LaunchedEffect(clearing) {
        while (clearing) {
            waitSeconds = ((waitMillis() + MILLIS_PER_SECOND - 1) / MILLIS_PER_SECOND).toInt()
            delay(timeMillis = 200)
        }
    }

    if (clearing) {
        PinKeypad(
            entry = entry,
            caption = if (waitSeconds > 0) "Wait ${waitSeconds}s" else "PIN to stand down",
            captionTint = if (waitSeconds > 0) Alert else Dim,
            onDigit = { digit ->
                // Swallowed, not queued, during the wait, so a code typed early cannot spend
                // the attempt the moment the wait ends.
                if (waitSeconds == 0) {
                    entry += digit
                    if (entry.length >= PIN_LENGTH) {
                        // No attempt limit by design: a wrong code only lengthens the wait, and
                        // locking a safe user out of their own watch would be worse.
                        if (onEnterPin(entry)) clearing = false
                        entry = ""
                    }
                }
            },
            onBackspace = { entry = entry.dropLast(n = 1) },
        )
    } else {
        Banner(
            headline = "Alert",
            detail = detail,
            tint = Alert,
            actionLabel = "I'm safe",
            onAction = { clearing = true },
        )
    }
}

private const val MILLIS_PER_SECOND = 1_000L

@Composable
private fun HoldPad(
    armed: Boolean,
    lowBatteryPercent: Int?,
    onOpenSettings: (() -> Unit)?,
    interruptedDeadline: Long?,
    onHold: () -> Unit,
    onRelease: () -> Unit,
    onInterrupt: () -> Unit,
) {
    val interruptedFor by produceState(remainingUntil(interruptedDeadline), interruptedDeadline) {
        value = remainingUntil(interruptedDeadline)
        while (interruptedDeadline != null) {
            delay(timeMillis = 250)
            value = remainingUntil(interruptedDeadline)
        }
    }

    // The gesture outlives recompositions, so it must call the latest callbacks, not the first.
    val currentOnHold by rememberUpdatedState(onHold)
    val currentOnRelease by rememberUpdatedState(onRelease)
    val currentOnInterrupt by rememberUpdatedState(onInterrupt)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(key1 = Unit) {
                detectTapGestures(
                    onPress = {
                        currentOnHold()
                        // A canceled gesture (an incoming call, a system dialog) is not a
                        // release: treating it as one would start a false alarm behind the
                        // system UI. The hold stays armed, on a deadline long enough for a call.
                        if (tryAwaitRelease()) currentOnRelease() else currentOnInterrupt()
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        onOpenSettings?.let { open ->
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 22.dp)
                    .background(color = Key, shape = CircleShape)
                    .clickable(onClick = open)
                    .padding(horizontal = 12.dp, vertical = 3.dp),
            ) {
                Text(text = "settings", color = Dim, fontSize = 9.sp)
            }
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = if (armed) "ON WATCH" else "HOLD",
                color = if (armed) Amber else Dim,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )
            Text(
                text = when {
                    interruptedFor > 0 -> "Hold to resume\nAlert in ${formatMinutes(interruptedFor)}"
                    armed -> "Release when safe"
                    else -> "Press and hold to arm"
                },
                color = if (interruptedFor > 0) Alert else Dim,
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 6.dp, start = 12.dp, end = 12.dp),
            )
            lowBatteryPercent?.let { percent ->
                Text(
                    text = "Battery $percent%. If the watch dies, no alert is sent.",
                    color = Alert,
                    fontSize = 10.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 8.dp, start = 14.dp, end = 14.dp),
                )
            }
        }
    }
}

private fun StandbyState.pendingDeadline(): Long? = when (this) {
    is StandbyState.Challenge -> deadlineMillis
    is StandbyState.Armed -> deadlineMillis
    else -> null
}

private fun restore(
    session: StandbySession,
    armedMarkers: ArmedMarkerStore,
    breaches: Breaches,
): StandbyState {
    val marker = armedMarkers.load() ?: return session.state
    val now = SystemClock.elapsedRealtime()
    if (StandbySession.isArmedMarkerUsable(marker, now)) {
        session.restoreArmed(
            heldSinceMillis = marker,
            openDeadlineMillis = breaches.openDeadline(),
            handledDeadlineMillis = breaches.handledDeadline(),
            nowMillis = now,
        )
    }
    // Rebooted, too old, or its deadline passed: drop it so it is not reconsidered.
    if (session.state !is StandbyState.Armed) armedMarkers.save(sinceMillis = null)
    return session.state
}

/** Bounded by the window, so a clock that jumps backwards cannot show more than five minutes. */
private fun remainingUntil(deadline: Long?): Long =
    deadline?.let { it - SystemClock.elapsedRealtime() }
        ?.coerceIn(0L, StandbySession.DEFAULT_INTERRUPTED_GRACE_MILLIS)
        ?: 0L

private fun formatMinutes(millis: Long): String {
    val seconds = (millis + MILLIS_PER_SECOND - 1) / MILLIS_PER_SECOND
    val rest = (seconds % SECONDS_PER_MINUTE).toString().padStart(length = 2, padChar = '0')
    return "${seconds / SECONDS_PER_MINUTE}:$rest"
}

private const val SECONDS_PER_MINUTE = 60
