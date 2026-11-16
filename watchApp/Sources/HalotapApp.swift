import SwiftUI
import SharedLogic

@main
struct HalotapApp: App {

    @State private var store: KeychainSettingsStore
    @State private var settings: HalotapSettings

    #if DEBUG
    // Debug only, and here rather than in StandbyView so the measurement cannot perturb the
    // screen it is measuring. A scene-phase change is the only moment the app is awake either
    // side of a suspension, so it is the only place a sleep can be observed at all.
    @Environment(\.scenePhase) private var scenePhase
    private let clockProbe = ClockProbeLog()
    #endif

    init() {
        let keychain = KeychainSettingsStore()
        #if DEBUG
        Self.resetIfUITesting(keychain)
        #endif
        _store = State(initialValue: keychain)
        _settings = State(initialValue: keychain.load())
    }

    #if DEBUG
    /// Forgets everything the app has ever stored, when launched with `uiTestReset`.
    ///
    /// DEBUG only, so it cannot ship, and checked before the first `load()` so the app comes
    /// up having genuinely never been set up.
    ///
    /// A UI test drives the app from a separate process and cannot reach inside it, so without
    /// this there is no way to say which app is being tested: every screen here is downstream
    /// of whether a PIN exists, and a suite that ran second would find the PIN the suite before
    /// it had set. The argument has no leading dash deliberately -- `-name` is how
    /// `UserDefaults` is told to override a key, and this must not quietly become one.
    ///
    /// The Keychain survives deleting the app, which is why clearing it is the test's problem
    /// at all; the `halotap.` defaults are the open breach token, the armed marker and the
    /// stand-down penalty, each of which would otherwise carry one test's breach into the next.
    private static func resetIfUITesting(_ keychain: KeychainSettingsStore) {
        guard ProcessInfo.processInfo.arguments.contains("uiTestReset") else { return }
        keychain.removeAll()
        let defaults = UserDefaults.standard
        for key in defaults.dictionaryRepresentation().keys where key.hasPrefix("halotap.") {
            defaults.removeObject(forKey: key)
        }
    }
    #endif

    var body: some Scene {
        WindowGroup {
            // No default PIN. An unconfigured install goes to setup rather than arming,
            // because a compiled-in fallback is exactly the thing that ends up shipping.
            if let secret = settings.secret {
                StandbyView(
                    secret: secret,
                    duressSecret: settings.duressSecret,
                    contacts: settings.contacts,
                    store: store,
                    onSettingsChanged: { settings = store.load() }
                )
                // Rebuilt when the contacts change, so a breach a moment later uses the
                // list the user just edited rather than the one captured at launch.
                .id(settings.contacts.count)
            } else {
                SetupView(store: store) { settings = store.load() }
            }
        }
        #if DEBUG
        .onChange(of: scenePhase) { _, phase in
            clockProbe.record(ClockProbe.sample(label: String(describing: phase)))
        }
        #endif
    }
}
