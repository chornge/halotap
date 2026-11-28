package com.halotap.app.settings

import com.halotap.app.BreachReason

/**
 * The last alert this watch sent. Written when the alert goes out and deliberately never erased:
 * clearing the alert screen is cosmetic, this record is the fact.
 *
 * Holds no phone numbers, no message body and nothing about who was contacted.
 */
data class AlertRecord(
    /** Wall-clock milliseconds since the epoch, for display only; never used to decide anything. */
    val occurredAtMillis: Long,
    val reason: BreachReason,
    /** What the escalation reported, as shown on the alert screen. */
    val detail: String,
)

/** The stored form of an [AlertRecord]: one string, so every platform stores the same format. */
object AlertRecords {

    fun encode(record: AlertRecord): String =
        "${record.occurredAtMillis}$SEPARATOR${record.reason.name}$SEPARATOR${record.detail}"

    /** Null for anything this version did not write; a half-parsed record is never guessed at. */
    fun decode(raw: String): AlertRecord? {
        val occurredAt = raw.substringBefore(SEPARATOR).toLongOrNull() ?: return null
        val rest = raw.substringAfter(SEPARATOR, missingDelimiterValue = "")
        val reason = reasonNamed(rest.substringBefore(SEPARATOR)) ?: return null
        return AlertRecord(
            occurredAtMillis = occurredAt,
            reason = reason,
            // Everything after the second separator, so a detail containing one survives.
            detail = rest.substringAfter(SEPARATOR, missingDelimiterValue = ""),
        )
    }

    fun reasonNamed(name: String): BreachReason? =
        BreachReason.entries.firstOrNull { it.name == name }

    private const val SEPARATOR = '|'
}
