package com.halotap.app.escalation

import com.halotap.app.BreachReason
import kotlin.coroutines.cancellation.CancellationException

/** Someone to reach when a session breaches. */
data class EmergencyContact(
    val name: String,
    val phoneNumber: String,
) {
    init {
        require(name.isNotBlank()) { "An emergency contact needs a name" }
        require(phoneNumber.isNotBlank()) { "An emergency contact needs a phone number" }
    }
}

/**
 * The text sent to contacts.
 *
 * Shared so both watches say the same thing: a recipient should not be able to tell which
 * device raised the alarm, and wording this blunt is easier to get right once.
 */
object BreachMessages {

    /**
     * The longest custom message accepted.
     *
     * Not arbitrary: a GSM-7 text is 160 characters, or 153 each once a message is split across
     * several, so this is two segments with the duress warning below still able to fit. Past
     * that, cost and the chance of a gateway truncating it both grow, and a message nobody
     * finishes reading is not a better message.
     */
    const val MAX_CUSTOM_LENGTH: Int = 280

    /**
     * What a duress breach adds, whatever else the message says.
     *
     * Held separately because it is the one sentence that is never the user's to drop. See
     * [forBreach].
     */
    const val DURESS_WARNING: String =
        "They are being forced to disarm and cannot speak freely. " +
            "Treat this as an emergency in progress."

    fun default(reason: BreachReason): String = when (reason) {
        BreachReason.WRONG_SECRET ->
            "Halotap alert: the disarm code was entered incorrectly. This may be a real emergency."
        BreachReason.DEADLINE_PASSED ->
            "Halotap alert: no disarm code was entered in time. This may be a real emergency."
        BreachReason.DURESS ->
            "Halotap alert: the duress code was entered. $DURESS_WARNING"
    }

    /**
     * The text to send, given whatever the user wrote.
     *
     * A null or blank [custom] means they never set one, and the built-in wording is used. The
     * defaults are deliberately clinical, and a user who wants to say "this is Dana, I walk
     * home past the station, call me before you call anyone else" is saying something the app
     * could never have written for them.
     *
     * **A duress breach always carries [DURESS_WARNING], custom message or not.** That sentence
     * is not a description of the alarm, it is an instruction to the person reading it: do not
     * phone them back expecting a normal conversation. The recipient cannot infer it, and the
     * user cannot be relied on to have written it, because they wrote their message calmly
     * months earlier and duress is the case where being misread costs the most. Appending it
     * is the one place this overrides what the user asked for, and both editors show the
     * finished text for every reason so that it is visible rather than a surprise.
     */
    fun forBreach(reason: BreachReason, custom: String?): String {
        val message = sanitize(custom) ?: return default(reason)
        if (reason != BreachReason.DURESS) return message
        return "${message.endingInStop()} $DURESS_WARNING"
    }

    /**
     * A custom message as it will be stored, or null for "use the default".
     *
     * Applied on the way in by every editor, so what is stored is already what will be sent and
     * the preview cannot disagree with the text. Whitespace-only is null rather than an empty
     * message: a user who clears the box means "go back to the default", not "send nothing".
     */
    fun sanitize(custom: String?): String? =
        custom?.trim()?.take(MAX_CUSTOM_LENGTH)?.ifBlank { null }

    /** So the appended warning does not run into the end of the user's own sentence. */
    private fun String.endingInStop(): String =
        if (last() in ".!?") this else "$this."
}

/** Everything a channel needs to raise the alarm. */
data class BreachContext(
    val reason: BreachReason,
    /**
     * When the breach happened, in **milliseconds since the Unix epoch**.
     *
     * The one timestamp in this app that is wall-clock rather than monotonic, and the contract
     * is spelled out because it was once broken. Every deadline is monotonic so that changing
     * the watch's time cannot move it — but this value leaves the device, in the webhook body
     * and in a user's own alert log, where "milliseconds since this watch last booted" means
     * nothing to the reader and cannot be compared against anything. Whoever receives a breach
     * needs to know what time it was.
     *
     * Nothing may be *decided* from this. It is for reporting only.
     */
    val occurredAtMillis: Long,
    val contacts: List<EmergencyContact>,
    val message: String,
)

/** What happened when one channel tried. */
sealed interface EscalationOutcome {
    /** The channel confirmed the alert went out. */
    data object Delivered : EscalationOutcome

    /**
     * Handed to the system, which reported no result.
     *
     * Not the same as [Delivered] and deliberately not folded into it. Placing a call on
     * watchOS goes through `openSystemURL`, which returns nothing at all — so reporting
     * success there would be a guess, and telling someone their emergency contacts were
     * alerted when that is unknown is the worst lie this app could tell.
     */
    data class Unconfirmed(val detail: String) : EscalationOutcome

    /** The channel is present but the user never set it up. Not a failure. */
    data object NotConfigured : EscalationOutcome

    data class Failed(val reason: String) : EscalationOutcome
}

/** One way of raising the alarm. */
interface EscalationChannel {
    /** Stable identifier, used in reporting and to let a user disable one channel. */
    val id: String

    suspend fun escalate(context: BreachContext): EscalationOutcome
}

/** What one channel did, paired with which channel did it. */
data class EscalationAttempt(
    val channelId: String,
    val outcome: EscalationOutcome,
)

/** How hard to try. */
enum class EscalationPolicy {
    /**
     * Run every channel, even after one succeeds. The default, because a breach is
     * exactly when redundancy is worth more than tidiness: SMS may be queued behind no
     * signal while a webhook goes straight out, and neither one knows about the other.
     */
    ALL_CHANNELS,

    /** Stop at the first delivery. For users who do not want duplicate alerts. */
    FIRST_SUCCESS,
}

/**
 * Runs the configured channels when a session breaches.
 *
 * Built so that the platform's own channel is always present and a user-supplied one is
 * *added* rather than swapping it out — losing the built-in alarm because a webhook was
 * misconfigured is the one failure this must not have.
 *
 * A channel that throws is recorded as [EscalationOutcome.Failed] and the rest still run.
 * One bad channel cannot take the alarm down with it.
 */
class Escalator(
    private val channels: List<EscalationChannel>,
    private val policy: EscalationPolicy = EscalationPolicy.ALL_CHANNELS,
) {
    suspend fun escalate(context: BreachContext): List<EscalationAttempt> {
        val attempts = mutableListOf<EscalationAttempt>()
        for (channel in channels) {
            @Suppress("TooGenericExceptionCaught") // A channel must never take the alarm down.
            val outcome = try {
                channel.escalate(context)
            } catch (cancellation: CancellationException) {
                // Not a channel failure, and not this function's to absorb. Recording it as
                // Failed would report the remaining channels as having been tried when the
                // escalation was actually abandoned, and would leave the coroutine running
                // after its caller asked it to stop.
                throw cancellation
            } catch (failure: Throwable) {
                EscalationOutcome.Failed(failure.message ?: failure::class.simpleName ?: "unknown")
            }
            attempts += EscalationAttempt(channel.id, outcome)
            if (policy == EscalationPolicy.FIRST_SUCCESS && outcome is EscalationOutcome.Delivered) {
                break
            }
        }
        return attempts
    }

    /** True only when a channel *confirmed* delivery. [EscalationOutcome.Unconfirmed] does not count. */
    fun succeeded(attempts: List<EscalationAttempt>): Boolean =
        attempts.any { it.outcome is EscalationOutcome.Delivered }

    /** True when something was handed off, confirmed or not. Weaker than [succeeded]. */
    fun attempted(attempts: List<EscalationAttempt>): Boolean =
        attempts.any {
            it.outcome is EscalationOutcome.Delivered || it.outcome is EscalationOutcome.Unconfirmed
        }
}
