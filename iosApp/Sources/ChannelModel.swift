import Foundation
import SharedLogic

/// The channel form's state, and getting a saved channel to the watch. Also kept in the iPhone's
/// Keychain, so the form shows what was saved and it can be resent.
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
    @Published private(set) var status: String

    private let store: KeychainSettingsStore
    private var hasSaved: Bool
    private var lastSent: Int64 = 0
    private var lastConfirmed: Int64 = 0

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
        hasSaved = saved != nil
        status = saved == nil ? "No channel saved." : "Connecting to your Apple Watch…"

        AppleSettingsLink.shared.startOnPhone { [weak self] stamp in
            self?.confirmed(stamp.int64Value)
        }

        if let channel = PhoneTestHooks.channelToSave {
            kind = channel.kind
            url = channel.url
            save()
            return
        }
        // Resent at every launch: WatchConnectivity keeps only the latest, and this reaches a watch
        // app installed or paired after the channel was saved.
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
            hasSaved = true
            status = "Saved. Sending it to your Apple Watch…"
            Task { await send(valid.config) }
        case let invalid as ChannelFormResultInvalid:
            problem = invalid.reason
        default:
            problem = "That channel cannot be saved."
        }
    }

    private func send(_ config: HttpEscalationConfig?) async {
        do {
            lastSent = try await AppleSettingsLink.shared.publishChannel(http: config).int64Value
            NSLog("HalotapSync: channel accepted for delivery to the watch")
            guard hasSaved else { return }
            status = lastConfirmed >= lastSent ? "On your Apple Watch."
                : SessionLink().isCounterpartInstalled
                ? "Saved. Your Apple Watch gets it the next time Halotap runs there."
                : "Saved. Install Halotap on your Apple Watch and it will be sent there."
        } catch {
            NSLog("HalotapSync: channel not sent: %@", error.localizedDescription)
            guard hasSaved else { return }
            status = "Saved on this iPhone, not yet sent: \(error.localizedDescription)"
        }
    }

    private func confirmed(_ stamp: Int64) {
        lastConfirmed = max(lastConfirmed, stamp)
        guard hasSaved, lastSent != 0, stamp >= lastSent else { return }
        NSLog("HalotapSync: the watch has the latest channel")
        status = "On your Apple Watch."
    }
}
