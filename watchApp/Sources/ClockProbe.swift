#if DEBUG
import Darwin
import Foundation

/// Debug-only measurement of which clocks keep counting while a worn watch sleeps, which no
/// simulator or XCTest run can show. Samples `AppClock.nowMillis()` itself, so the verdict is
/// about whatever `AppClock` is wired to.
struct ClockSample: Codable, Equatable {

    let appClockMillis: Int64

    /// Stops while the watch is suspended, so its loss shows how long the watch slept.
    let dispatchUptimeMillis: Int64

    let continuousMillis: Int64

    let uptimeRawMillis: Int64

    let monotonicRawMillis: Int64

    /// The reference the other clocks are judged against.
    let epochMillis: Int64

    /// What prompted the sample, so a gap can be attributed to something the user did.
    let label: String
}

/// How much each clock thinks passed between two samples, against how much really did.
struct ClockSpan: Equatable {
    let from: String
    let to: String
    let wallMillis: Int64
    let appClockMillis: Int64
    let dispatchMillis: Int64
    let continuousMillis: Int64
    let uptimeRawMillis: Int64
    let monotonicRawMillis: Int64

    /// Real time the app's clock failed to count, by which every deadline would run late.
    var appClockLostMillis: Int64 { wallMillis - appClockMillis }

    /// Time the watch spent suspended.
    var dispatchLostMillis: Int64 { wallMillis - dispatchMillis }

    var continuousLostMillis: Int64 { wallMillis - continuousMillis }
    var uptimeRawLostMillis: Int64 { wallMillis - uptimeRawMillis }
    var monotonicRawLostMillis: Int64 { wallMillis - monotonicRawMillis }
}

enum ClockProbe {

    static func sample(label: String, now: Date = Date()) -> ClockSample {
        ClockSample(
            appClockMillis: AppClock.nowMillis(),
            dispatchUptimeMillis: Int64(DispatchTime.now().uptimeNanoseconds / nanosPerMilli),
            continuousMillis: machTicksToMillis(mach_continuous_time()),
            uptimeRawMillis: Int64(clock_gettime_nsec_np(CLOCK_UPTIME_RAW) / nanosPerMilli),
            monotonicRawMillis: Int64(clock_gettime_nsec_np(CLOCK_MONOTONIC_RAW) / nanosPerMilli),
            epochMillis: Int64(now.timeIntervalSince1970 * 1000),
            label: label
        )
    }

    static func span(from earlier: ClockSample, to later: ClockSample) -> ClockSpan {
        ClockSpan(
            from: earlier.label,
            to: later.label,
            wallMillis: later.epochMillis - earlier.epochMillis,
            appClockMillis: later.appClockMillis - earlier.appClockMillis,
            dispatchMillis: later.dispatchUptimeMillis - earlier.dispatchUptimeMillis,
            continuousMillis: later.continuousMillis - earlier.continuousMillis,
            uptimeRawMillis: later.uptimeRawMillis - earlier.uptimeRawMillis,
            monotonicRawMillis: later.monotonicRawMillis - earlier.monotonicRawMillis
        )
    }

    static func spans(_ samples: [ClockSample]) -> [ClockSpan] {
        guard samples.count > 1 else { return [] }
        return zip(samples, samples.dropFirst()).map { span(from: $0, to: $1) }
    }

    /// The span where the app's clock lost the most; ties go to the longest sleep, so a clean
    /// reading still surfaces the gap that proves the watch slept.
    static func worstSpan(_ samples: [ClockSample]) -> ClockSpan? {
        spans(samples).max {
            ($0.appClockLostMillis, $0.dispatchLostMillis) < ($1.appClockLostMillis, $1.dispatchLostMillis)
        }
    }

    private static let nanosPerMilli: UInt64 = 1_000_000

    private static let timebase: (numer: UInt64, denom: UInt64) = {
        var info = mach_timebase_info_data_t()
        mach_timebase_info(&info)
        return (UInt64(info.numer), UInt64(info.denom))
    }()

    private static func machTicksToMillis(_ ticks: UInt64) -> Int64 {
        // Divided before multiplying so it cannot overflow UInt64; the rounding is negligible.
        Int64(ticks / timebase.denom * timebase.numer / nanosPerMilli)
    }
}

/// Persisted so samples survive the suspension and relaunch being measured.
struct ClockProbeLog {

    static let limit = 60

    private let defaults: UserDefaults
    private let key = "halotap.debug.clockSamples"

    init(defaults: UserDefaults = .standard) {
        self.defaults = defaults
    }

    func samples() -> [ClockSample] {
        guard let data = defaults.data(forKey: key),
              let decoded = try? JSONDecoder().decode([ClockSample].self, from: data)
        else { return [] }
        return decoded
    }

    func record(_ sample: ClockSample) {
        let updated = Self.appending(sample, to: samples(), limit: Self.limit)
        guard let data = try? JSONEncoder().encode(updated) else { return }
        defaults.set(data, forKey: key)
    }

    func clear() {
        defaults.removeObject(forKey: key)
    }

    static func appending(
        _ sample: ClockSample,
        to existing: [ClockSample],
        limit: Int = limit
    ) -> [ClockSample] {
        Array((existing + [sample]).suffix(limit))
    }
}

enum ClockFormat {
    static func duration(_ millis: Int64) -> String {
        let total = abs(millis)
        let sign = millis < 0 ? "-" : ""
        if total < 1_000 { return "\(sign)\(total)ms" }
        let seconds = total / 1_000
        if seconds < 60 { return "\(sign)\(seconds).\((total % 1_000) / 100)s" }
        let minutes = seconds / 60
        if minutes < 60 { return "\(sign)\(minutes)m \(seconds % 60)s" }
        return "\(sign)\(minutes / 60)h \(minutes % 60)m"
    }

    /// Allows a second of slack: sampling is not atomic and the network can nudge the wall clock.
    static func verdict(_ span: ClockSpan) -> String {
        let lost = span.appClockLostMillis
        let slept = span.dispatchLostMillis

        if lost > 1_000 {
            return "FAIL: the app clock lost \(duration(lost)) of \(duration(span.wallMillis)). "
                + "A 10s deadline really took \(duration(10_000 + lost))."
        }
        // A clean app clock proves nothing unless the watch actually slept.
        guard slept > 1_000 else {
            return "INCONCLUSIVE: the app clock counted the whole \(duration(span.wallMillis)), "
                + "but the watch never slept. Leave it longer with your wrist down."
        }
        return "PASS: the app clock counted the whole \(duration(span.wallMillis)) "
            + "across \(duration(slept)) of sleep. The old clock would have lost all of it."
    }
}
#endif
