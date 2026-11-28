import Foundation
import SharedLogic

/// The channel form's state, and getting a saved channel to the watch.
///
/// Validation is the shared `ChannelForm`, the same rules the Android phone applies, so the two
/// phones cannot disagree about what a valid channel is. The channel is kept in this phone's
/// Keychain as well as sent, so the form shows what was saved and it can be sent again.
@MainActor
final class ChannelModel: ObservableObject {

    enum Kind: String, CaseIterable, Identifiable {
        case none = "None"
        case webhook = "Webhook"
        case twilio = "Twilio"

        var id: Self { self }

        var channel: ChannelKind {
            switch self {
            case .none: return .none
            case .webhook: return .webhook
            case .twilio: return .twilio
            }
        }
    }

    @Published var kind: Kind
    @Published var url: String
    @Published var accountSid: String
    @Published var authToken: String
    @Published var fromNumber: String
    @Published private(set) var problem: String?
    @Published private(set) var status: String = "Connecting to your Apple Watch…"

    private let store: KeychainSettingsStore

    init(store: KeychainSettingsStore) {
        self.store = store
        let saved = store.load().http
        let webhook = saved as? HttpEscalationConfigWebhook
        let twilio = saved as? HttpEscalationConfigTwilio
        kind = webhook != nil ? .webhook : twilio != nil ? .twilio : .none
        url = webhook?.url ?? ""
        accountSid = twilio?.accountSid ?? ""
        authToken = twilio?.authToken ?? ""
        fromNumber = twilio?.fromNumber ?? ""

        AppleSettingsLink.shared.startOnPhone()

        if let channel = PhoneTestHooks.channelToSave {
            kind = channel.kind
            url = channel.url
            save()
            return
        }
        // Sent again at every launch. WatchConnectivity keeps only the latest, so this is
        // harmless when the watch already has it -- and it is what reaches a watch app that was
        // installed, or a watch that was paired, after the channel was first saved.
        Task { await send(saved) }
    }

    func save() {
        let result = ChannelForm.shared.parse(
            kind: kind.channel,
            url: url,
            accountSid: accountSid,
            authToken: authToken,
            fromNumber: fromNumber
        )
        switch result {
        case let valid as ChannelFormResultValid:
            problem = nil
            store.saveHttpConfig(config: valid.config)
            Task { await send(valid.config) }
        case let invalid as ChannelFormResultInvalid:
            problem = invalid.reason
        default:
            problem = "That channel cannot be saved."
        }
    }

    private func send(_ config: HttpEscalationConfig?) async {
        do {
            try await AppleSettingsLink.shared.publishChannel(http: config)
            NSLog("HalotapSync: channel accepted for delivery to the watch")
            // Accepted for delivery is all WatchConnectivity ever reports, so say exactly that.
            status = SessionLink.shared.isCounterpartInstalled
                ? "Saved. Your Apple Watch gets it the next time Halotap runs there."
                : "Saved. Install Halotap on your Apple Watch and it will be sent there."
        } catch {
            // Usually no paired watch, or the watch app is not installed yet. The channel is
            // still saved here, and the next launch sends it again.
            NSLog("HalotapSync: channel not sent: %@", error.localizedDescription)
            status = "Saved on this iPhone, not yet sent: \(error.localizedDescription)"
        }
    }
}
