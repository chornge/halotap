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
        UITestHooks.resetIfAsked(keychain)
        _store = State(initialValue: keychain)
        let loaded = keychain.load()
        _settings = State(initialValue: loaded)
        #if DEBUG
        // What `make pair-check` reads to prove a channel sent from the iPhone survived into
        // the Keychain and a relaunch. The kind only: never a URL or a token, even in Debug.
        let kind = loaded.http is HttpEscalationConfigWebhook ? "webhook"
            : loaded.http is HttpEscalationConfigTwilio ? "twilio" : "no"
        NSLog("HalotapSync: watch holds %@ channel", kind)
        #endif
    }


    var body: some Scene {
        WindowGroup {
            Group {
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
            // The alert channel arrives from the iPhone app over WatchConnectivity. Started at
            // launch, because a channel sent while the watch app was closed is delivered just
            // after activation; then a catch-up for anything that landed before that. Both
            // write straight into the Keychain the breach path reads, so the next breach uses
            // it. The breach path loads the channel at breach time, so nothing here needs to
            // rebuild StandbyView.
            .task {
                AppleSettingsLink.shared.startOnWatch(store: store) { settings = store.load() }
                if (try? await AppleSettingsLink.shared.catchUp(store: store))?.boolValue == true {
                    settings = store.load()
                }
            }
        }
        #if DEBUG
        .onChange(of: scenePhase) { _, phase in
            clockProbe.record(ClockProbe.sample(label: String(describing: phase)))
        }
        #endif
    }
}
