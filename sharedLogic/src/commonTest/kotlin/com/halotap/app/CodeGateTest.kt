package com.halotap.app

import com.halotap.app.settings.InMemoryStandDownPenaltyStore
import kotlin.test.Test
import kotlin.test.assertEquals

class CodeGateTest {

    private val secret = DisarmSecret.ofPin("1234")
    private val duress = DisarmSecret.ofPin("9876")

    @Test
    fun theCurrentPinOpensIt() {
        val gate = CodeGate(secret, duress, InMemoryStandDownPenaltyStore())

        assertEquals(CodeGateResult.OPENED, gate.unlock(entry = "1234", nowMillis = 0))
    }

    /** "Wrong PIN" for the duress code would tell whoever forced it that it is not the PIN. */
    @Test
    fun theDuressCodeOpensADecoyAndLeavesNoTraceInTheWait() {
        val penalties = InMemoryStandDownPenaltyStore()
        val gate = CodeGate(secret, duress, penalties)
        gate.unlock(entry = "0000", nowMillis = 0)

        val afterTheWait = StandbySession.FIRST_STAND_DOWN_PENALTY_MILLIS

        assertEquals(CodeGateResult.DECOY, gate.unlock(entry = duress.encoded, nowMillis = afterTheWait))
        assertEquals(0, penalties.loadFailures())
        assertEquals(0L, gate.waitMillis(nowMillis = afterTheWait))
    }

    @Test
    fun withoutADuressCodeEveryOtherEntryIsRefused() {
        val gate = CodeGate(secret, duressSecret = null, InMemoryStandDownPenaltyStore())

        assertEquals(CodeGateResult.REFUSED, gate.unlock(entry = duress.encoded, nowMillis = 0))
    }

    @Test
    fun anEntryDuringTheWaitIsNotLookedAtEvenWhenRight() {
        val gate = CodeGate(secret, duress, InMemoryStandDownPenaltyStore())
        gate.unlock(entry = "0000", nowMillis = 0)

        assertEquals(CodeGateResult.REFUSED, gate.unlock(entry = "1234", nowMillis = 1_000))
        assertEquals(CodeGateResult.REFUSED, gate.unlock(entry = duress.encoded, nowMillis = 1_000))
        assertEquals(
            CodeGateResult.OPENED,
            gate.unlock(entry = "1234", nowMillis = StandbySession.FIRST_STAND_DOWN_PENALTY_MILLIS),
        )
    }

    @Test
    fun theWaitDoublesUpToTheCeiling() {
        val gate = CodeGate(secret, duress, InMemoryStandDownPenaltyStore())
        var now = 0L
        val waits = (1..8).map {
            gate.unlock(entry = "0000", nowMillis = now)
            gate.waitMillis(now).also { now += it }
        }

        assertEquals(listOf(2_000L, 4_000L, 8_000L, 16_000L, 32_000L, 60_000L, 60_000L, 60_000L), waits)
    }

    @Test
    fun theRightPinClearsTheCount() {
        val penalties = InMemoryStandDownPenaltyStore()
        val gate = CodeGate(secret, duress, penalties)
        gate.unlock(entry = "0000", nowMillis = 0)

        gate.unlock(entry = "1234", nowMillis = 10_000)

        assertEquals(0, penalties.loadFailures())
        assertEquals(0L, gate.waitMillis(nowMillis = 10_000))
    }

    @Test
    fun guessingHereSlowsTheAlertScreenToo() {
        val penalties = InMemoryStandDownPenaltyStore()
        CodeGate(secret, duress, penalties).unlock(entry = "0000", nowMillis = 0)

        val session = StandbySession(secret = secret, penalties = penalties)

        assertEquals(
            StandbySession.FIRST_STAND_DOWN_PENALTY_MILLIS,
            session.standDownDelayMillis(nowMillis = 0),
        )
    }

    @Test
    fun aWaitFromBeforeARebootIsDropped() {
        val penalties = InMemoryStandDownPenaltyStore(failures = 3, readyAtMillis = 1_000_000)
        val gate = CodeGate(secret, duress, penalties)

        assertEquals(0L, gate.waitMillis(nowMillis = 5))
    }
}
