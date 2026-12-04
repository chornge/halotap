package com.halotap.app.escalation

import com.halotap.app.BreachReason
import kotlin.coroutines.cancellation.CancellationException

data class EmergencyContact(
    val name: String,
    val phoneNumber: String,
) {
    init {
        require(name.isNotBlank()) { "An emergency contact needs a name" }
        require(phoneNumber.isNotBlank()) { "An emergency contact needs a phone number" }
    }
}

/** The text sent to contacts, shared so both watches word an alert identically. */
object BreachMessages {

    /**
     * A custom alert fits in two GSM-7 SMS segments (2 × 153 characters), and a duress alert,
     * warning included, in three. The slack absorbs characters such as € that count double.
     */
    const val MAX_CUSTOM_LENGTH: Int = 280

    /** Appended to every duress alert, custom message or not. */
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
     * The text to send. A null or blank [custom] uses the built-in wording.
     *
     * A duress breach always carries [DURESS_WARNING], even with a custom message: the recipient
     * must know not to call back expecting a normal conversation.
     */
    fun forBreach(reason: BreachReason, custom: String?): String {
        val message = sanitize(custom) ?: return default(reason)
        if (reason != BreachReason.DURESS) return message
        return "${message.endingInStop()} $DURESS_WARNING"
    }

    /**
     * A custom message as it will be stored, or null for "use the default" (including when it is
     * whitespace-only). Applied on input, so what is stored is exactly what will be sent.
     */
    fun sanitize(custom: String?): String? =
        custom?.trim()?.take(MAX_CUSTOM_LENGTH)?.ifBlank { null }

    private fun String.endingInStop(): String =
        if (last() in ".!?") this else "$this."
}

data class BreachContext(
    val reason: BreachReason,
    /**
     * Milliseconds since the Unix epoch: the one wall-clock timestamp, because it leaves the
     * device. For reporting only; nothing may be decided from it.
     */
    val occurredAtMillis: Long,
    val contacts: List<EmergencyContact>,
    val message: String,
    /**
     * Something was stored but could not be read back, so an empty [contacts] or a missing
     * channel may be a storage fault rather than a choice. Nothing configured then counts as failed.
     */
    val settingsUnreadable: Boolean = false,
)

sealed interface EscalationOutcome {
    /**
     * The channel confirmed it sent the alert: the network accepted the text, Twilio queued it, or
     * the webhook answered 2xx. No channel confirms that a contact's phone received it.
     */
    data object Sent : EscalationOutcome

    /**
     * Handed to the system, which reported no result. Deliberately distinct from [Sent]: an
     * alert must never be reported as sent when that is unknown.
     */
    data class Unconfirmed(val detail: String) : EscalationOutcome

    /** The channel is present but the user never set it up. Not a failure. */
    data object NotConfigured : EscalationOutcome

    data class Failed(val reason: String) : EscalationOutcome

    /**
     * Some contacts were reached, or handed to the radio, and the rest failed. [reached] holds the
     * phone numbers not to send to again; [reason] says why the others failed.
     */
    data class Partial(val reached: Set<String>, val reason: String) : EscalationOutcome

    companion object {
        const val UNREADABLE_SETTINGS: String = "the saved settings could not be read"
    }
}

/**
 * [outcome], except that nothing configured is a failure when the settings could not be read:
 * contacts lost to a storage fault must not pass for contacts never added.
 */
fun outcomeGiven(outcome: EscalationOutcome, settingsUnreadable: Boolean): EscalationOutcome =
    if (settingsUnreadable && outcome is EscalationOutcome.NotConfigured) {
        EscalationOutcome.Failed(EscalationOutcome.UNREADABLE_SETTINGS)
    } else {
        outcome
    }

interface EscalationChannel {
    /** Stable identifier, used in reporting. */
    val id: String

    suspend fun escalate(context: BreachContext): EscalationOutcome
}

data class EscalationAttempt(
    val channelId: String,
    val outcome: EscalationOutcome,
)

enum class EscalationPolicy {
    /** Run every channel, even after one succeeds: a breach is when redundancy matters most. */
    ALL_CHANNELS,

    /** Stop at the first channel that confirms it sent the alert. */
    FIRST_SUCCESS,
}

/**
 * Runs the configured channels when a session breaches.
 *
 * A user-supplied channel is added alongside the platform's own, never in place of it. A
 * channel that throws is recorded as [EscalationOutcome.Failed] and the rest still run.
 */
class Escalator(
    private val channels: List<EscalationChannel>,
    private val policy: EscalationPolicy = EscalationPolicy.ALL_CHANNELS,
) {
    /**
     * [progress] is what earlier runs for this breach did: a channel that finished is reported as
     * it was and not run again, and one that reached some contacts sends only to the rest.
     */
    suspend fun escalate(
        context: BreachContext,
        progress: EscalationProgress = EscalationProgress(),
    ): List<EscalationAttempt> {
        val attempts = mutableListOf<EscalationAttempt>()
        for (channel in channels) {
            val outcome = progress.finished(channel.id) ?: run(channel, context, progress)
            attempts += EscalationAttempt(channel.id, outcome)
            if (policy == EscalationPolicy.FIRST_SUCCESS && outcome is EscalationOutcome.Sent) {
                break
            }
        }
        return attempts
    }

    private suspend fun run(
        channel: EscalationChannel,
        context: BreachContext,
        progress: EscalationProgress,
    ): EscalationOutcome {
        val earlier = progress.reached(channel.id)
        val remaining = context.copy(contacts = context.contacts.filterNot { it.phoneNumber in earlier })

        @Suppress("TooGenericExceptionCaught") // A channel must never take the alarm down.
        val outcome = try {
            channel.escalate(remaining)
        } catch (cancellation: CancellationException) {
            // Cancellation is not a channel failure and must propagate.
            throw cancellation
        } catch (failure: Throwable) {
            EscalationOutcome.Failed(failure.message ?: failure::class.simpleName ?: "unknown")
        }

        val settled = outcomeGiven(outcome, context.settingsUnreadable)
        if (earlier.isEmpty()) return settled
        return when (settled) {
            is EscalationOutcome.Failed -> EscalationOutcome.Partial(earlier, settled.reason)
            is EscalationOutcome.Partial -> settled.copy(reached = earlier + settled.reached)
            is EscalationOutcome.Unconfirmed -> settled
            // The rest were reached now, or nobody is left to send to.
            else -> EscalationOutcome.Sent
        }
    }

    /** True only when a channel *confirmed* sending. [EscalationOutcome.Unconfirmed] does not count. */
    fun succeeded(attempts: List<EscalationAttempt>): Boolean =
        attempts.any { it.outcome is EscalationOutcome.Sent || it.outcome is EscalationOutcome.Partial }

    /** True when something was handed off, confirmed or not. Weaker than [succeeded]. */
    fun attempted(attempts: List<EscalationAttempt>): Boolean =
        attempts.any {
            it.outcome is EscalationOutcome.Sent ||
                it.outcome is EscalationOutcome.Unconfirmed ||
                it.outcome is EscalationOutcome.Partial
        }
}
