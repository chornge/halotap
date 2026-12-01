import SwiftUI
import SharedLogic

/// The iPhone companion: it only sets the bring-your-own alert channel. Contacts, the alert
/// message, the PIN and the duress code stay on the watch; this app never sees them.
@main
struct HalotapPhoneApp: App {

    @StateObject private var model = ChannelModel(store: PhoneTestHooks.resetIfAsked(KeychainSettingsStore()))

    var body: some Scene {
        WindowGroup {
            ChannelView(model: model)
        }
    }
}
