package com.halotap.app.settings

/**
 * Remembers that a hold was in progress, so it survives the process.
 *
 * Unencrypted and separate from [SettingsStore] so arming never waits on a Keystore round trip;
 * the value is a [com.halotap.app.StandbySession.CLOCK_CONTRACT] timestamp, not a secret.
 */
interface ArmedMarkerStore {
    /** Pass null when the hold ends, however it ends. */
    fun save(sinceMillis: Long?)

    fun load(): Long?
}

/** For tests and previews. */
class InMemoryArmedMarkerStore(private var value: Long? = null) : ArmedMarkerStore {
    override fun save(sinceMillis: Long?) {
        value = sinceMillis
    }

    override fun load(): Long? = value
}
