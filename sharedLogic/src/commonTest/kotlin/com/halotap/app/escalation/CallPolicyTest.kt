package com.halotap.app.escalation

import com.halotap.app.BreachReason
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CallPolicyTest {

    @Test
    fun everyOrdinaryBreachCalls() {
        listOf(BreachReason.WRONG_SECRET, BreachReason.DEADLINE_PASSED).forEach { reason ->
            listOf(true, false).forEach { hasAlertChannel ->
                assertTrue(
                    CallPolicy.shouldCall(reason, hasAlertChannel),
                    "$reason, channel $hasAlertChannel",
                )
            }
        }
    }

    @Test
    fun aDuressBreachWithAnAlertChannelDoesNotCall() {
        assertFalse(CallPolicy.shouldCall(BreachReason.DURESS, hasAlertChannel = true))
    }

    @Test
    fun aDuressBreachWithNoAlertChannelStillCalls() {
        assertTrue(CallPolicy.shouldCall(BreachReason.DURESS, hasAlertChannel = false))
    }
}
