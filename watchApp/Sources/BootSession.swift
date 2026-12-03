import Darwin
import Foundation
import SharedLogic

/// What Wear OS clears when the watch boots, cleared at the first launch after a restart instead,
/// because watchOS tells apps nothing about one. The armed marker and the open breach are
/// `AppClock` readings, which restart at zero, so one taken early in the previous boot reads as
/// recent and would bring back a hold that ended with the restart.
enum BootSession {

    static func clearIfRestarted(
        defaults: UserDefaults,
        markers: ArmedMarkerStore,
        tokens: UserDefaultsBreachTokens,
        currentID: String? = currentID()
    ) {
        guard let currentID else { return }
        let lastID = defaults.string(forKey: key)
        guard lastID != currentID else { return }

        // No record: a new install, or the first launch of a version that keeps one. Neither is a
        // restart.
        if lastID != nil {
            markers.save(sinceMillis: nil)
            tokens.clearOpen()
        }
        // Recorded last, so a launch cut short before this point clears again.
        defaults.set(currentID, forKey: key)
    }

    /// The kernel's identifier for the running boot, or nil if the system withholds it.
    static func currentID() -> String? {
        var size = 0
        guard sysctlbyname(name, nil, &size, nil, 0) == 0, size > 0 else { return nil }
        var buffer = [CChar](repeating: 0, count: size)
        guard sysctlbyname(name, &buffer, &size, nil, 0) == 0 else { return nil }
        let id = String(cString: buffer)
        return id.isEmpty ? nil : id
    }

    private static let name = "kern.bootsessionuuid"
    private static let key = "halotap.bootSession"
}
