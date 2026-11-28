package com.halotap.app

/**
 * Whether a session was still open when the watch lost power. Deliberately not a trigger for
 * escalation: a boot can come hours later, so the user is told instead.
 */
object PowerLoss {

    /**
     * True when the watch died armed (a marker ahead of [nowMillis], since the monotonic clock
     * resets on boot) or with a challenge never recorded as handled.
     *
     * @param armedSinceMillis the persisted armed marker, or null if there was none
     * @param nowMillis monotonic time since this boot
     * @param openBreachToken the last challenge deadline recorded, or 0 if none is open
     * @param handledBreachToken the last breach recorded as handled, or 0
     */
    fun interruptedSessionFound(
        armedSinceMillis: Long?,
        nowMillis: Long,
        openBreachToken: Long,
        handledBreachToken: Long,
    ): Boolean {
        val armedBeforeReboot = armedSinceMillis != null && armedSinceMillis > nowMillis
        val challengeNeverResolved = openBreachToken != 0L && openBreachToken != handledBreachToken
        return armedBeforeReboot || challengeNeverResolved
    }
}
