import XCTest
import SharedLogic
@testable import Halotap

/// Clearing an alert, called across the Kotlin-to-Swift bridge the way the view calls it:
/// Kotlin default arguments do not cross into Swift, so the call itself needs pinning.
final class StandDownBridgeTests: XCTestCase {

    private func breachedSession(
        penalties: StandDownPenaltyStore = InMemoryStandDownPenaltyStore(failures: 0, readyAtMillis: 0)
    ) -> StandbySession {
        let session = StandbySession(
            secret: DisarmSecret.companion.ofPin(digits: "1234"),
            maxAttempts: 2,
            graceMillis: 10_000,
            interruptedGraceMillis: StandbySession.companion.DEFAULT_INTERRUPTED_GRACE_MILLIS,
            duressSecret: DisarmSecret.companion.ofPin(digits: "9876"),
            penalties: penalties
        )
        _ = session.hold(nowMillis: 0)
        _ = session.release(nowMillis: 0)
        _ = session.submit(entry: "0000", nowMillis: 1)
        _ = session.submit(entry: "0000", nowMillis: 2)
        return session
    }

    func testTheSetupActuallyBreaches() {
        XCTAssertTrue(breachedSession().state is StandbyStateBreached)
    }

    func testTheRealPinClearsTheAlert() {
        let session = breachedSession()
        XCTAssertTrue(session.clearBreach(entry: "1234", nowMillis: 100) is StandbyStateIdle)
    }

    func testAWrongCodeLeavesTheAlertStanding() {
        let session = breachedSession()
        XCTAssertTrue(session.clearBreach(entry: "0000", nowMillis: 100) is StandbyStateBreached)
    }

    func testTheDuressCodeDoesNotClearTheAlert() {
        // Whoever forced the duress code out of the user must not be able to clear the alert.
        let session = breachedSession()
        XCTAssertTrue(session.clearBreach(entry: "9876", nowMillis: 100) is StandbyStateBreached)
    }

    func testClearingLeavesTheAppUsable() {
        let session = breachedSession()
        _ = session.clearBreach(entry: "1234", nowMillis: 100)
        XCTAssertTrue(session.hold(nowMillis: 105) is StandbyStateArmed)
    }

    func testAWrongCodeBuysAGrowingWait() {
        // The wait is what stops the four-digit stand-down being brute-forced.
        let session = breachedSession()
        _ = session.clearBreach(entry: "0000", nowMillis: 100)
        XCTAssertEqual(session.standDownDelayMillis(nowMillis: 100), 2_000)

        // Refused during the wait even though it is the right code.
        XCTAssertTrue(session.clearBreach(entry: "1234", nowMillis: 500) is StandbyStateBreached)
        XCTAssertTrue(session.clearBreach(entry: "1234", nowMillis: 2_200) is StandbyStateIdle)
    }

    func testTheWaitSurvivesTheSessionThatEarnedIt() {
        let penalties = InMemoryStandDownPenaltyStore(failures: 0, readyAtMillis: 0)

        _ = breachedSession(penalties: penalties).clearBreach(entry: "0000", nowMillis: 100)

        let reopened = breachedSession(penalties: penalties)
        XCTAssertEqual(reopened.standDownDelayMillis(nowMillis: 100), 2_000)
        XCTAssertTrue(reopened.clearBreach(entry: "1234", nowMillis: 500) is StandbyStateBreached)
    }

    func testTheUserDefaultsStoreRoundTripsAcrossTheBridge() {
        let suite = "halotap.tests.standdown"
        let defaults = UserDefaults(suiteName: suite)!
        defaults.removePersistentDomain(forName: suite)
        defer { defaults.removePersistentDomain(forName: suite) }

        let store = UserDefaultsStandDownPenaltyStore(defaults: defaults)
        XCTAssertEqual(store.loadFailures(), 0)
        XCTAssertEqual(store.loadReadyAtMillis(), 0)

        store.save(failures: 3, readyAtMillis: 8_000)

        let reopened = UserDefaultsStandDownPenaltyStore(defaults: defaults)
        XCTAssertEqual(reopened.loadFailures(), 3)
        XCTAssertEqual(reopened.loadReadyAtMillis(), 8_000)
    }

    func testADeadlineFromBeforeARebootIsNotHonored() {
        // Monotonic readings restart on reboot, so a stored value far above now is from last boot.
        XCTAssertEqual(
            StandbySession.companion.standDownReadyAt(
                storedReadyAtMillis: 9_000_000,
                nowMillis: 1_200,
                maxPenaltyMillis: StandbySession.companion.MAX_STAND_DOWN_PENALTY_MILLIS
            ),
            0
        )
    }
}
