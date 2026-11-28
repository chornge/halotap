import Foundation
import SharedLogic

/// Everything a UI test makes the app do differently. Every hook is behind `#if DEBUG`, so a
/// release build never reads the arguments and always uses the shipped values.
enum UITestHooks {

    /// Forgets everything the app has stored; the Keychain outlives deleting the app.
    static func resetIfAsked(_ keychain: KeychainSettingsStore) {
        #if DEBUG
        guard asked(for: "uiTestReset") else { return }
        keychain.removeAll()
        let defaults = UserDefaults.standard
        for key in defaults.dictionaryRepresentation().keys where key.hasPrefix("halotap.") {
            defaults.removeObject(forKey: key)
        }
        #endif
    }

    /// Milliseconds to disarm. Stretched in slow motion: XCUITest types too slowly on a watch
    /// simulator for a PIN to fit the real window.
    static var graceMillis: Int64 {
        slowMotion ? 10 * 60 * 1000 : StandbySession.companion.DEFAULT_GRACE_MILLIS
    }

    /// How long "Disarmed" stays up. Stretched in slow motion: XCUITest polls about once a
    /// second and can miss it.
    static var disarmConfirmationSeconds: Double {
        slowMotion ? 6 : 0.6
    }

    /// Stretches every standby timing at once, so an out-of-process harness can keep up.
    private static var slowMotion: Bool {
        #if DEBUG
        return asked(for: "uiTestSlowMotion")
        #else
        return false
        #endif
    }

    #if DEBUG
    /// No leading dash: a `-name value` launch argument would also override a `UserDefaults` key.
    private static func asked(for hook: String) -> Bool {
        ProcessInfo.processInfo.arguments.contains(hook)
    }
    #endif
}
