import Foundation
import SharedLogic

/// The two things a UI test needs this app to do differently, in one place so the whole
/// test-only surface can be read at once rather than found by grep.
///
/// Every hook is behind `#if DEBUG`. In a release build the arguments are never read and the
/// values below are the shipped ones, which is the only reason it is acceptable for a
/// personal-safety app to have a switch that shortens its own defences at all.
///
/// Why any of this exists: XCUITest drives the app from a separate process, so the two things
/// it cannot do are put the device into a known state and keep up with the app's own clock.
/// Both are properties of the harness, not of the app.
enum UITestHooks {

    /// Forgets everything the app has ever stored.
    ///
    /// The Keychain outlives deleting an app, so without this the second test to run would
    /// find the PIN the first one chose and would be testing a different app from the one it
    /// describes. The `halotap.` defaults are the open breach token, the armed marker and the
    /// stand-down penalty, each of which would otherwise carry one test's breach into the next.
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

    /// How long the user has to disarm, in milliseconds.
    ///
    /// Ten seconds, except in slow motion. XCUITest taps a watch simulator at roughly a second
    /// and a half per key, so a four-digit PIN does not fit inside the real window: the
    /// challenge breaches halfway through the entry and the test ends up asserting against the
    /// alert screen instead of the keypad.
    static var graceMillis: Int64 {
        slowMotion ? 10 * 60 * 1000 : StandbySession.companion.DEFAULT_GRACE_MILLIS
    }

    /// How long "Disarmed" stays up before the watch returns to idle, in seconds.
    ///
    /// Six tenths of a second is right for a person, who is holding the watch and watching it.
    /// It is not enough for a harness in another process: XCUITest polls for an element about
    /// once a second, so the confirmation can come and go between two looks. A test that
    /// asserts a duress code is drawn exactly like a real disarm has to be able to see the
    /// screen it is comparing.
    static var disarmConfirmationSeconds: Double {
        slowMotion ? 6 : 0.6
    }

    /// Stretches every timing on the standby screen at once.
    ///
    /// One flag rather than one per constant, because they are all the same request: let an
    /// out-of-process harness keep up. None of these durations is what the UI tests are for.
    /// The ten-second deadline is covered by the shared `StandbySession` tests, which drive the
    /// clock directly, and by the one UI test that opens a challenge and never types into it,
    /// which runs at full speed.
    private static var slowMotion: Bool {
        #if DEBUG
        return asked(for: "uiTestSlowMotion")
        #else
        return false
        #endif
    }

    #if DEBUG
    /// No leading dash, deliberately: `-name value` is how `UserDefaults` is told to override
    /// a key, and a launch argument of this app must not quietly become one.
    private static func asked(for hook: String) -> Bool {
        ProcessInfo.processInfo.arguments.contains(hook)
    }
    #endif
}
