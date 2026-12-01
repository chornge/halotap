package com.halotap.app.escalation

import com.halotap.app.BreachReason

/** When the Apple Watch's built-in call belongs in an escalation. */
object CallPolicy {

    /**
     * A call shows on the watch, and a duress breach must look like a disarm, so it dials only
     * when no alert channel can reach anyone instead.
     */
    fun shouldCall(reason: BreachReason, hasAlertChannel: Boolean): Boolean =
        reason != BreachReason.DURESS || !hasAlertChannel
}
