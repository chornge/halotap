package com.halotap.app

/**
 * The secret that disarms a standby session. A PIN and a swipe pattern share one canonical
 * string encoding, so the session logic never cares which the user chose.
 */
class DisarmSecret private constructor(
    /**
     * Exposed solely so a [com.halotap.app.settings.SettingsStore] can persist it. Never log it,
     * show it, or put it in a crash report.
     */
    val encoded: String,
) {

    /** Constant-time over the characters; only the length leaks, which the input UI shows anyway. */
    fun matches(entry: String): Boolean {
        if (entry.length != encoded.length) return false
        var difference = 0
        for (index in encoded.indices) {
            difference = difference or (encoded[index].code xor entry[index].code)
        }
        return difference == 0
    }

    // Value equality, so reloading the same code from storage never builds a new session.
    override fun equals(other: Any?): Boolean = other is DisarmSecret && other.encoded == encoded

    override fun hashCode(): Int = encoded.hashCode()

    // The default would print the hash code, which gives a short PIN away.
    override fun toString(): String = "DisarmSecret"

    companion object {
        const val MIN_PIN_LENGTH: Int = 4
        const val MAX_PIN_LENGTH: Int = 12
        const val MIN_PATTERN_NODES: Int = 4

        fun ofPin(digits: String): DisarmSecret {
            require(digits.length in MIN_PIN_LENGTH..MAX_PIN_LENGTH) {
                "A PIN must be $MIN_PIN_LENGTH to $MAX_PIN_LENGTH digits, was ${digits.length}"
            }
            require(digits.all { it.isDigit() }) { "A PIN must contain digits only" }
            return DisarmSecret(digits)
        }

        /** A swipe pattern, given as the node indices it visits in order. */
        fun ofPattern(nodes: List<Int>): DisarmSecret {
            require(nodes.size >= MIN_PATTERN_NODES) {
                "A pattern must visit at least $MIN_PATTERN_NODES nodes, was ${nodes.size}"
            }
            require(nodes.all { it >= 0 }) { "Pattern node indices must not be negative" }
            require(nodes.zipWithNext().none { (a, b) -> a == b }) {
                "A pattern cannot visit the same node twice in a row"
            }
            return DisarmSecret(nodes.joinToString(separator = "-"))
        }

        /** Encodes an in-progress entry the same way [ofPattern] encodes a stored pattern. */
        fun encodePatternEntry(nodes: List<Int>): String = nodes.joinToString(separator = "-")

        /** Rebuilds a secret from [encoded], for loading one back out of storage. */
        fun ofEncoded(encoded: String): DisarmSecret {
            require(encoded.isNotBlank()) { "A stored secret cannot be blank" }
            return DisarmSecret(encoded)
        }
    }
}
