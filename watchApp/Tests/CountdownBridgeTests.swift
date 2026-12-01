import XCTest
import SharedLogic
@testable import Halotap

/// The disarm countdown, called across the Kotlin-to-Swift bridge the way the keypad calls it.
final class CountdownBridgeTests: XCTestCase {

    private func challenging() -> StandbySession {
        let session = StandbySession(
            secret: DisarmSecret.companion.ofPin(digits: "1234"),
            maxAttempts: 2,
            graceMillis: 10_000,
            interruptedGraceMillis: StandbySession.companion.DEFAULT_INTERRUPTED_GRACE_MILLIS,
            duressSecret: nil,
            penalties: InMemoryStandDownPenaltyStore(failures: 0, readyAtMillis: 0)
        )
        _ = session.hold(nowMillis: 0)
        _ = session.release(nowMillis: 0)
        return session
    }

    func testFullWhenTheChallengeOpens() {
        XCTAssertEqual(challenging().remainingFraction(nowMillis: 0), 1.0, accuracy: 0.0001)
    }

    func testItDrainsWithTheClock() {
        let session = challenging()
        XCTAssertEqual(session.remainingFraction(nowMillis: 5_000), 0.5, accuracy: 0.0001)
        XCTAssertEqual(session.remainingMillis(nowMillis: 5_000), 7_500 - 2_500)
    }

    func testItStopsAtEmpty() {
        let session = challenging()
        XCTAssertEqual(session.remainingFraction(nowMillis: 30_000), 0.0, accuracy: 0.0001)
        XCTAssertEqual(session.remainingMillis(nowMillis: 30_000), 0)
    }

    func testAWrongEntryRefillsIt() {
        let session = challenging()
        _ = session.submit(entry: "0000", nowMillis: 9_000)
        XCTAssertEqual(session.remainingFraction(nowMillis: 9_000), 1.0, accuracy: 0.0001)
    }

    func testNothingToShowOutsideAChallenge() {
        let session = StandbySession(
            secret: DisarmSecret.companion.ofPin(digits: "1234"),
            maxAttempts: 2,
            graceMillis: 10_000,
            interruptedGraceMillis: StandbySession.companion.DEFAULT_INTERRUPTED_GRACE_MILLIS,
            duressSecret: nil,
            penalties: InMemoryStandDownPenaltyStore(failures: 0, readyAtMillis: 0)
        )
        XCTAssertEqual(session.remainingFraction(nowMillis: 0), 0.0, accuracy: 0.0001)
    }

    /// The standby screen hands this deadline to the system and counts it down on the hold pad.
    func testAnInterruptedHoldsDeadlineCrossesTheBridge() {
        let session = challenging()
        _ = session.reset()
        _ = session.hold(nowMillis: 0)

        _ = session.interrupt(nowMillis: 1_000)

        let grace = StandbySession.companion.DEFAULT_INTERRUPTED_GRACE_MILLIS
        XCTAssertEqual(session.deadlineMillis()?.int64Value, 1_000 + grace)
        XCTAssertEqual(session.interruptedRemainingMillis(nowMillis: 61_000), grace - 60_000)
        XCTAssertTrue(session.state is StandbyStateArmed, "an interruption opened a challenge")
    }
}
