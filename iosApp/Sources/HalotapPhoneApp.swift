import SwiftUI
import SharedLogic

/// The iPhone companion to the Apple Watch app.
///
/// It exists for one job: the bring-your-own alert channel -- a webhook or the user's own
/// Twilio account -- which is what lets a breach reach every contact rather than dialling one.
/// Nobody can type a URL or an auth token on a watch, so this is where it is entered. Everything
/// else (contacts, the alert message, the PIN, the duress code) is set on the watch and stays
/// there; this app never sees it.
@main
struct HalotapPhoneApp: App {

    @StateObject private var model = ChannelModel(store: KeychainSettingsStore())

    var body: some Scene {
        WindowGroup {
            ChannelView(model: model)
        }
    }
}
