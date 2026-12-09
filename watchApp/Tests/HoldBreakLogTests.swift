import SwiftUI
import XCTest
@testable import Halotap

final class HoldBreakLogTests: XCTestCase {

    private let suite = "HoldBreakLogTests"
    private var defaults: UserDefaults!
    private var log: HoldBreakLog!

    override func setUp() {
        super.setUp()
        defaults = UserDefaults(suiteName: suite)
        defaults.removePersistentDomain(forName: suite)
        log = HoldBreakLog(defaults: defaults)
    }

    override func tearDown() {
        defaults.removePersistentDomain(forName: suite)
        super.tearDown()
    }

    func testNothingIsRecordedUntilAHoldBreaks() {
        XCTAssertNil(log.last())
    }

    func testTheBackgroundWinsOverTheScreen() {
        XCTAssertEqual(HoldBreak.cause(phase: .background, dimmed: true), .background)
        XCTAssertEqual(HoldBreak.cause(phase: .inactive, dimmed: true), .dimmed)
        XCTAssertEqual(HoldBreak.cause(phase: .inactive, dimmed: false), .paused)
    }

    func testOnlyTheFirstReturnIsKept() {
        log.record(.paused, atMillis: 1_000)
        log.markBack(atMillis: 1_300)
        log.markBack(atMillis: 9_000)

        XCTAssertEqual(log.last(), HoldBreak(atMillis: 1_000, cause: .paused, backAfterMillis: 300))
    }

    func testAPauseThatDimsBeforeItEndsIsADim() {
        log.record(.paused, atMillis: 1_000)
        log.markDimmed()

        XCTAssertEqual(log.last()?.cause, .dimmed)
    }

    func testDimmingAfterTheReturnChangesNothing() {
        log.record(.paused, atMillis: 1_000)
        log.markBack(atMillis: 1_200)
        log.markDimmed()

        XCTAssertEqual(log.last()?.cause, .paused)
    }

    func testDimmingInTheBackgroundStaysABackgroundBreak() {
        log.record(.background, atMillis: 1_000)
        log.markDimmed()

        XCTAssertEqual(log.last()?.cause, .background)
    }

    func testARestartKeepsTheBreakThatEndedTheOldProcess() {
        log.record(.background, atMillis: 1_000)
        log.recordRestart(atMillis: 61_000)

        XCTAssertEqual(log.last(), HoldBreak(atMillis: 1_000, cause: .background, backAfterMillis: nil))
    }

    func testARestartWithNothingOpenIsRecorded() {
        log.record(.paused, atMillis: 1_000)
        log.markBack(atMillis: 1_200)
        log.recordRestart(atMillis: 61_000)

        XCTAssertEqual(log.last(), HoldBreak(atMillis: 61_000, cause: .restarted, backAfterMillis: nil))
    }

    func testABreakOlderThanARestorableHoldDoesNotExplainARestart() {
        log.record(.background, atMillis: 1_000)
        log.recordRestart(atMillis: 1_000 + 61 * 60 * 1000)

        XCTAssertEqual(log.last()?.cause, .restarted)
    }

    func testSummaries() {
        XCTAssertEqual(
            HoldBreak(atMillis: 0, cause: .paused, backAfterMillis: 300).summary,
            "Paused, screen lit, back after 0.3 s"
        )
        XCTAssertEqual(
            HoldBreak(atMillis: 0, cause: .dimmed, backAfterMillis: 42_000).summary,
            "Screen dimmed, back after 42 s"
        )
        XCTAssertEqual(
            HoldBreak(atMillis: 0, cause: .background, backAfterMillis: 300_000).summary,
            "Sent to the background, back after 5 min"
        )
        XCTAssertEqual(
            HoldBreak(atMillis: 0, cause: .dimmed, backAfterMillis: nil).summary,
            "Screen dimmed, not back yet"
        )
        XCTAssertEqual(
            HoldBreak(atMillis: 0, cause: .restarted, backAfterMillis: 50).summary,
            "Halotap restarted"
        )
    }
}
