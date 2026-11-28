package com.halotap.app.settings

/**
 * How many stand-down codes have been got wrong, and when another will be looked at. Must
 * outlive the process, or relaunching the app would reset the penalty.
 *
 * Kept out of [SettingsStore] so a wrong code never waits on a Keystore round trip. Deadlines use
 * the [com.halotap.app.StandbySession.CLOCK_CONTRACT] clock.
 */
interface StandDownPenaltyStore {

    fun loadFailures(): Int

    /** Zero when a code will be looked at now. */
    fun loadReadyAtMillis(): Long

    /** Written together, so a count is never stored without its deadline. */
    fun save(failures: Int, readyAtMillis: Long)
}

/** For tests and previews; nothing survives a restart. */
class InMemoryStandDownPenaltyStore(
    private var failures: Int = 0,
    private var readyAtMillis: Long = 0L,
) : StandDownPenaltyStore {

    override fun loadFailures(): Int = failures

    override fun loadReadyAtMillis(): Long = readyAtMillis

    override fun save(failures: Int, readyAtMillis: Long) {
        this.failures = failures
        this.readyAtMillis = readyAtMillis
    }
}
