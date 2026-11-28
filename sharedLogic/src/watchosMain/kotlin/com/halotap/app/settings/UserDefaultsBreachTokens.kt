package com.halotap.app.settings

import platform.Foundation.NSUserDefaults

/**
 * Which breach is open, and which one has been dealt with. The token is the challenge deadline,
 * unique per challenge.
 *
 * Stored as Doubles: `NSInteger` is 32-bit on arm64_32, and a millisecond clock overflows that in
 * about 24 days of uptime.
 */
class UserDefaultsBreachTokens(
    private val defaults: NSUserDefaults = NSUserDefaults.standardUserDefaults,
) {

    fun openToken(): Long = defaults.doubleForKey(KEY_OPEN).toLong()

    fun handledToken(): Long = defaults.doubleForKey(KEY_HANDLED).toLong()

    fun open(token: Long) = defaults.setDouble(token.toDouble(), KEY_OPEN)

    /** Call on disarm, or a normal disarm looks unresolved on the next launch. */
    fun clearOpen() = defaults.removeObjectForKey(KEY_OPEN)

    fun markHandled(token: Long) = defaults.setDouble(token.toDouble(), KEY_HANDLED)

    private companion object {
        const val KEY_OPEN = "halotap.breach.open"
        const val KEY_HANDLED = "halotap.breach.handled"
    }
}
