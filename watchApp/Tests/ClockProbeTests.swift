import XCTest
@testable import Halotap

final class ClockProbeTests: XCTestCase {

    private func sample(
        label: String,
        appClock: Int64,
        dispatch: Int64,
        continuous: Int64,
        uptimeRaw: Int64,
        monotonicRaw: Int64,
        epoch: Int64
    ) -> ClockSample {
        ClockSample(
            appClockMillis: appClock,
            dispatchUptimeMillis: dispatch,
            continuousMillis: continuous,
            uptimeRawMillis: uptimeRaw,
            monotonicRawMillis: monotonicRaw,
            epochMillis: epoch,
            label: label
        )
    }

    /// Five minutes asleep: sleep-counting clocks advance by all of it, uptime clocks only by
    /// the two seconds awake.
    private func sleptFiveMinutes() -> [ClockSample] {
        [
            sample(label: "inactive", appClock: 10_000, dispatch: 10_000, continuous: 10_000,
                   uptimeRaw: 10_000, monotonicRaw: 10_000, epoch: 1_700_000_000_000),
            sample(label: "active", appClock: 312_000, dispatch: 12_000, continuous: 312_000,
                   uptimeRaw: 12_000, monotonicRaw: 312_000, epoch: 1_700_000_302_000),
        ]
    }

    /// The same gap with the app clock reading an uptime clock, which stops while asleep.
    private func sleptFiveMinutesOnTheOldClock() -> [ClockSample] {
        sleptFiveMinutes().map { original in
            sample(label: original.label, appClock: original.dispatchUptimeMillis,
                   dispatch: original.dispatchUptimeMillis, continuous: original.continuousMillis,
                   uptimeRaw: original.uptimeRawMillis, monotonicRaw: original.monotonicRawMillis,
                   epoch: original.epochMillis)
        }
    }

    func testTheWallClockSpanIsRealElapsedTime() {
        let span = ClockProbe.span(from: sleptFiveMinutes()[0], to: sleptFiveMinutes()[1])
        XCTAssertEqual(span.wallMillis, 302_000)
    }

    func testTheFixedAppClockLosesNothingAcrossASleep() {
        let span = ClockProbe.span(from: sleptFiveMinutes()[0], to: sleptFiveMinutes()[1])
        XCTAssertEqual(span.appClockMillis, 302_000)
        XCTAssertEqual(span.appClockLostMillis, 0)
        // The uptime clock saw only the two seconds awake, which proves the gap was sleep.
        XCTAssertEqual(span.dispatchMillis, 2_000)
        XCTAssertEqual(span.dispatchLostMillis, 300_000)
    }

    func testTheOldClockLosesTheWholeSleep() {
        let old = sleptFiveMinutesOnTheOldClock()
        let span = ClockProbe.span(from: old[0], to: old[1])
        XCTAssertEqual(span.appClockLostMillis, 300_000)
    }

    func testAClockThatCountsSleepLosesNothing() {
        let span = ClockProbe.span(from: sleptFiveMinutes()[0], to: sleptFiveMinutes()[1])
        XCTAssertEqual(span.continuousLostMillis, 0)
        XCTAssertEqual(span.monotonicRawLostMillis, 0)
        XCTAssertEqual(span.uptimeRawLostMillis, 300_000)
    }

    func testOneSampleHasNoSpanToReport() {
        XCTAssertTrue(ClockProbe.spans([sleptFiveMinutes()[0]]).isEmpty)
        XCTAssertTrue(ClockProbe.spans([]).isEmpty)
        XCTAssertNil(ClockProbe.worstSpan([]))
    }

    func testTheWorstGapIsTheOneSurfaced() {
        var samples = sleptFiveMinutesOnTheOldClock()
        samples.append(
            sample(label: "inactive", appClock: 13_000, dispatch: 13_000, continuous: 313_000,
                   uptimeRaw: 13_000, monotonicRaw: 313_000, epoch: 1_700_000_303_000)
        )
        let worst = ClockProbe.worstSpan(samples)
        XCTAssertEqual(worst?.appClockLostMillis, 300_000)
        XCTAssertEqual(worst?.to, "active")
    }

    func testAnAppClockThatStoppedReadsAsAFailureWithTheConsequenceSpelledOut() {
        let old = sleptFiveMinutesOnTheOldClock()
        let verdict = ClockFormat.verdict(ClockProbe.span(from: old[0], to: old[1]))
        XCTAssertTrue(verdict.hasPrefix("FAIL:"), verdict)
        XCTAssertTrue(verdict.contains("lost 5m 0s"), verdict)
        XCTAssertTrue(verdict.contains("10s deadline really took 5m 10s"), verdict)
    }

    func testHoldingAcrossRealSleepReadsAsAPass() {
        let verdict = ClockFormat.verdict(
            ClockProbe.span(from: sleptFiveMinutes()[0], to: sleptFiveMinutes()[1])
        )
        XCTAssertTrue(verdict.hasPrefix("PASS:"), verdict)
        XCTAssertTrue(verdict.contains("across 5m 0s of sleep"), verdict)
    }

    func testAWatchThatNeverSleptProvesNothingEitherWay() {
        let awake = [
            sample(label: "a", appClock: 1_000, dispatch: 1_000, continuous: 1_000,
                   uptimeRaw: 1_000, monotonicRaw: 1_000, epoch: 1_700_000_000_000),
            sample(label: "b", appClock: 61_000, dispatch: 61_000, continuous: 61_000,
                   uptimeRaw: 61_000, monotonicRaw: 61_000, epoch: 1_700_000_060_000),
        ]
        let verdict = ClockFormat.verdict(ClockProbe.span(from: awake[0], to: awake[1]))
        XCTAssertTrue(verdict.hasPrefix("INCONCLUSIVE:"), verdict)
    }

    func testSubSecondNoiseIsNotReportedAsAPausedClock() {
        let jittery = [
            sample(label: "a", appClock: 1_000, dispatch: 1_000, continuous: 1_000,
                   uptimeRaw: 1_000, monotonicRaw: 1_000, epoch: 1_700_000_000_000),
            sample(label: "b", appClock: 61_000, dispatch: 61_000, continuous: 61_000,
                   uptimeRaw: 61_000, monotonicRaw: 61_000, epoch: 1_700_000_060_400),
        ]
        let verdict = ClockFormat.verdict(ClockProbe.span(from: jittery[0], to: jittery[1]))
        XCTAssertFalse(verdict.hasPrefix("FAIL:"), verdict)
    }

    func testTheLogIsBoundedAndDropsTheOldestFirst() {
        // `value` is hoisted: six inline Int64 conversions here time out the Swift type-checker.
        let many: [ClockSample] = (0..<10).map { index in
            let value = Int64(index)
            return sample(label: "s\(index)", appClock: value, dispatch: value,
                          continuous: value, uptimeRaw: value, monotonicRaw: value, epoch: value)
        }
        var kept: [ClockSample] = []
        for one in many { kept = ClockProbeLog.appending(one, to: kept, limit: 4) }

        XCTAssertEqual(kept.count, 4)
        XCTAssertEqual(kept.map(\.label), ["s6", "s7", "s8", "s9"])
    }

    func testSamplesSurviveBeingWrittenAndReadBack() {
        let suite = "halotap.tests.clockprobe"
        let defaults = UserDefaults(suiteName: suite)!
        defaults.removePersistentDomain(forName: suite)
        defer { defaults.removePersistentDomain(forName: suite) }

        let log = ClockProbeLog(defaults: defaults)
        XCTAssertTrue(log.samples().isEmpty)

        log.record(sleptFiveMinutes()[0])
        log.record(sleptFiveMinutes()[1])

        let reopened = ClockProbeLog(defaults: defaults)
        XCTAssertEqual(reopened.samples(), sleptFiveMinutes())
        XCTAssertEqual(ClockProbe.worstSpan(reopened.samples())?.dispatchLostMillis, 300_000)
        XCTAssertEqual(ClockProbe.worstSpan(reopened.samples())?.appClockLostMillis, 0)

        reopened.clear()
        XCTAssertTrue(reopened.samples().isEmpty)
    }

    func testEveryClockIsReadAndAdvances() {
        let first = ClockProbe.sample(label: "first")
        Thread.sleep(forTimeInterval: 0.05)
        let second = ClockProbe.sample(label: "second")

        XCTAssertGreaterThan(second.appClockMillis, first.appClockMillis)
        XCTAssertGreaterThan(second.dispatchUptimeMillis, first.dispatchUptimeMillis)
        XCTAssertGreaterThan(second.continuousMillis, first.continuousMillis)
        XCTAssertGreaterThan(second.uptimeRawMillis, first.uptimeRawMillis)
        XCTAssertGreaterThan(second.monotonicRawMillis, first.monotonicRawMillis)
        XCTAssertGreaterThan(second.epochMillis, first.epochMillis)
    }

    func testTheTwoApisForTheSameClockAgree() {
        let now = ClockProbe.sample(label: "now")
        XCTAssertLessThan(abs(now.dispatchUptimeMillis - now.uptimeRawMillis), 50)
        XCTAssertLessThan(abs(now.continuousMillis - now.monotonicRawMillis), 50)
    }

    func testTheAppClockIsTheOneThatCountsSleep() {
        // Asserted as agreement with the continuous clock, not difference from the uptime one:
        // on a host that has never slept those two are identical.
        let now = ClockProbe.sample(label: "now")
        XCTAssertLessThan(
            abs(now.appClockMillis - now.continuousMillis), 50,
            "AppClock.nowMillis() must read a clock that counts time spent asleep"
        )
    }

    func testTheAppClockIsNeverBehindTheUptimeClock() {
        let now = ClockProbe.sample(label: "now")
        XCTAssertGreaterThanOrEqual(now.appClockMillis, now.uptimeRawMillis - 50)
    }

    func testTheAppClockIsNotTheWallClock() {
        // Time since boot is orders of magnitude short of time since 1970, so this is never close.
        let now = ClockProbe.sample(label: "now")
        XCTAssertLessThan(now.appClockMillis, now.epochMillis / 2)
    }

}
