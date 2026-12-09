import Foundation
import SharedLogic
import SwiftUI

/// What watchOS did the last time it broke a hold, kept so Settings can show it. A hold that
/// breaks mid-walk, with no call or notification to blame, cannot be explained any other way.
struct HoldBreak: Codable, Equatable {

    enum Cause: String, Codable {
        case dimmed
        case background
        /// Not active with the screen still lit, as under a system alert or Siri.
        case paused
        /// A hold restored at launch with no break on record: the app died while active.
        case restarted
    }

    let atMillis: Int64
    var cause: Cause
    /// Nil until Halotap is active again.
    var backAfterMillis: Int64?

    static func cause(phase: ScenePhase, dimmed: Bool) -> Cause {
        if phase == .background { return .background }
        return dimmed ? .dimmed : .paused
    }

    var summary: String {
        let what: String
        switch cause {
        case .dimmed: what = "Screen dimmed"
        case .background: what = "Sent to the background"
        case .paused: what = "Paused, screen lit"
        case .restarted: return "Halotap restarted"
        }
        guard let back = backAfterMillis else { return what + ", not back yet" }
        return what + ", back after " + Self.duration(back)
    }

    static func duration(_ millis: Int64) -> String {
        if millis < 10_000 { return String(format: "%.1f s", Double(millis) / 1000) }
        if millis < 120_000 { return "\(millis / 1000) s" }
        return "\(millis / 60_000) min"
    }
}

struct HoldBreakLog {
    let defaults: UserDefaults

    func last() -> HoldBreak? {
        guard let data = defaults.data(forKey: Self.key) else { return nil }
        return try? JSONDecoder().decode(HoldBreak.self, from: data)
    }

    func record(_ cause: HoldBreak.Cause, atMillis: Int64) {
        save(HoldBreak(atMillis: atMillis, cause: cause, backAfterMillis: nil))
    }

    /// The screen can dim a moment after the app stops being active.
    func markDimmed() {
        guard var open = last(), open.backAfterMillis == nil, open.cause == .paused else { return }
        open.cause = .dimmed
        save(open)
    }

    func markBack(atMillis: Int64) {
        guard var open = last(), open.backAfterMillis == nil else { return }
        open.backAfterMillis = max(0, atMillis - open.atMillis)
        save(open)
    }

    /// Keeps a recent break that never came back: that break is what ended the old process.
    func recordRestart(atMillis: Int64) {
        if let open = last(), open.backAfterMillis == nil,
           atMillis - open.atMillis < StandbySession.companion.MAX_RESTORE_AGE_MILLIS {
            return
        }
        record(.restarted, atMillis: atMillis)
    }

    private func save(_ entry: HoldBreak) {
        defaults.set(try? JSONEncoder().encode(entry), forKey: Self.key)
    }

    private static let key = "halotap.lastHoldBreak"
}
