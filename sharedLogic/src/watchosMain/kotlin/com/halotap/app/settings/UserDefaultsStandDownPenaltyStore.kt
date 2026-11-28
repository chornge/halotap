package com.halotap.app.settings

import platform.Foundation.NSUserDefaults

/**
 * The stand-down penalty in NSUserDefaults.
 *
 * Stored as Doubles, never via `setInteger`: `NSInteger` is 32-bit on arm64_32 but 64-bit on other
 * targets, so its Kotlin type differs between targets.
 */
class UserDefaultsStandDownPenaltyStore(
    private val defaults: NSUserDefaults = NSUserDefaults.standardUserDefaults,
) : StandDownPenaltyStore {

    override fun loadFailures(): Int = defaults.doubleForKey(KEY_FAILURES).toInt()

    override fun loadReadyAtMillis(): Long = defaults.doubleForKey(KEY_READY_AT).toLong()

    override fun save(failures: Int, readyAtMillis: Long) {
        defaults.setDouble(failures.toDouble(), KEY_FAILURES)
        defaults.setDouble(readyAtMillis.toDouble(), KEY_READY_AT)
    }

    private companion object {
        const val KEY_FAILURES = "halotap.standDown.failures"
        const val KEY_READY_AT = "halotap.standDown.readyAt"
    }
}
