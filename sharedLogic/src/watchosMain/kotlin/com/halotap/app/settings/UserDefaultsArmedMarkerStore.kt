package com.halotap.app.settings

import platform.Foundation.NSUserDefaults

/**
 * The armed marker in NSUserDefaults, not the Keychain: it is a clock reading, not a secret.
 *
 * Stored as a Double: `NSInteger` is 32-bit on arm64_32, and a millisecond clock overflows that in
 * about 24 days of uptime.
 */
class UserDefaultsArmedMarkerStore(
    private val defaults: NSUserDefaults = NSUserDefaults.standardUserDefaults,
) : ArmedMarkerStore {

    override fun save(sinceMillis: Long?) {
        if (sinceMillis == null) {
            defaults.removeObjectForKey(KEY)
        } else {
            defaults.setDouble(sinceMillis.toDouble(), KEY)
        }
    }

    // objectForKey first: doubleForKey returns 0.0 for a missing key, which is
    // indistinguishable from a genuine marker written in the first millisecond after boot.
    override fun load(): Long? =
        if (defaults.objectForKey(KEY) == null) null else defaults.doubleForKey(KEY).toLong()

    private companion object {
        const val KEY = "halotap.armedSince"
    }
}
