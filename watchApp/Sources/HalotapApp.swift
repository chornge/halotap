import SwiftUI
import SharedLogic

@main
struct HalotapApp: App {

    @State private var store: KeychainSettingsStore
    @State private var settings: HalotapSettings

    #if DEBUG
    // A scene-phase change is the only moment the app is awake on either side of a suspension.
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
        // Matched by Scripts/pair-check.sh. The kind only: never a URL or a token, even in Debug.
        let kind = loaded.http is HttpEscalationConfigWebhook ? "webhook"
            : loaded.http is HttpEscalationConfigTwilio ? "twilio" : "no"
        NSLog("HalotapSync: watch holds %@ channel", kind)
        #endif
    }


    var body: some Scene {
        WindowGroup {
            Group {
                // No default PIN: an unconfigured install goes to setup, never to a fallback.
                if let secret = settings.secret {
                    StandbyView(
                        secret: secret,
                        duressSecret: settings.duressSecret,
                        contacts: settings.contacts,
                        store: store,
                        onSettingsChanged: { settings = store.load() }
                    )
                    // Rebuilt when the contacts change, so a breach uses the edited list.
                    .id(settings.contacts.count)
                } else {
                    SetupView(store: store) { settings = store.load() }
                }
            }
            // Started at launch: a channel sent while the app was closed arrives just after
            // activation. The catch-up covers anything delivered before that.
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
