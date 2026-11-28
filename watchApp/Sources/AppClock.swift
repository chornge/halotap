import Darwin
import Foundation

enum AppClock {

    /// Monotonic milliseconds since boot, including time asleep; every deadline is measured on
    /// this. Not the wall clock, which the user can change, and not `mach_absolute_time` or
    /// `DispatchTime`, which stop while the watch is suspended. The reset on boot is relied on
    /// to recognise readings from before a reboot.
    static func nowMillis() -> Int64 {
        Int64(clock_gettime_nsec_np(CLOCK_MONOTONIC_RAW) / nanosPerMilli)
    }

    /// Wall-clock milliseconds, for reporting only. Nothing may be decided from it: the user can
    /// change it and the network can step it.
    static func epochMillis() -> Int64 {
        Int64(Date().timeIntervalSince1970 * 1000)
    }

    private static let nanosPerMilli: UInt64 = 1_000_000
}
