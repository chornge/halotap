import SwiftUI
import SharedLogic

/// Who gets alerted, and the state of the codes.
struct SettingsView: View {
    let store: SettingsStore
    let onChanged: () -> Void

    @Environment(\.dismiss) private var dismiss
    @Environment(\.scenePhase) private var scenePhase
    @State private var settings: HalotapSettings
    /// Nil until the system answers, so no warning flashes before the answer is known.
    @State private var reach: NotificationReach?
    @State private var pickingContact = false
    @State private var editingMessage = false
    @State private var editing: CodeEditorView.Mode?
    @State private var lastAlert: AlertRecord?
    private let penalties = UserDefaultsStandDownPenaltyStore(defaults: .standard)
    #if DEBUG
    @State private var showingClockProbe = false
    #endif

    private static let whenFormatter: DateFormatter = {
        let formatter = DateFormatter()
        formatter.dateStyle = .short
        formatter.timeStyle = .short
        return formatter
    }()

    init(store: SettingsStore, onChanged: @escaping () -> Void) {
        self.store = store
        self.onChanged = onChanged
        _settings = State(initialValue: store.load())
        _lastAlert = State(initialValue: store.loadLastAlert())
    }

    /// Never shows the token or the full URL: this screen is glanced at in public.
    private var channelSummary: String {
        switch settings.http {
        case let webhook as HttpEscalationConfigWebhook:
            return "Webhook to \(URL(string: webhook.url)?.host ?? "your server") · set on iPhone"
        case let twilio as HttpEscalationConfigTwilio:
            return "Twilio SMS from \(twilio.fromNumber) · set on iPhone"
        default:
            return "None. A breach calls one contact. Add a webhook or Twilio in the Halotap iPhone app to alert everyone."
        }
    }

    private func describe(_ detail: String) -> String {
        detail.isEmpty ? "Alert raised" : detail
    }

    var body: some View {
        List {
            Section {
                if settings.contacts.isEmpty {
                    Text("No one will be alerted yet.")
                        .font(.system(size: 12))
                        .foregroundColor(.red)
                } else {
                    ForEach(settings.contacts, id: \.phoneNumber) { contact in
                        VStack(alignment: .leading, spacing: 1) {
                            Text(contact.name).font(.system(size: 14))
                            Text(contact.phoneNumber)
                                .font(.system(size: 11))
                                .foregroundColor(.gray)
                        }
                        .swipeActions {
                            Button("Remove", role: .destructive) { remove(contact) }
                        }
                    }
                }
                Button("Add contact") { pickingContact = true }
                    .font(.system(size: 13))
            } header: {
                Text("Emergency contacts")
            }

            Section {
                notificationStatus
            } header: {
                Text("Notifications")
            }

            // Read-only: nobody can type a URL or token on a watch, so the iPhone app sets it.
            Section {
                Text(channelSummary)
                    .font(.system(size: 12))
                    .foregroundColor(settings.http == nil ? .orange : .primary)
            } header: {
                Text("Alert channel")
            }

            Section {
                Button("Change PIN") { editing = .changePin }
                    .font(.system(size: 13))
            } header: {
                Text("Disarm PIN")
            }

            Section {
                Text(settings.alertMessage ?? "Built-in wording")
                    .font(.system(size: 11))
                    .foregroundColor(settings.alertMessage == nil ? .gray : .primary)
                Button("Edit message") { editingMessage = true }
                    .font(.system(size: 13))
            } header: {
                Text("Alert message")
            }

            if let alert = lastAlert {
                Section {
                    Text(Self.whenFormatter.string(
                        from: Date(timeIntervalSince1970: Double(alert.occurredAtMillis) / 1000)
                    ))
                    .font(.system(size: 13))
                    Text(describe(alert.detail))
                        .font(.system(size: 11))
                        .foregroundColor(.gray)
                } header: {
                    Text("Last alert")
                }
            }

            Section {
                Text(settings.duressSecret == nil ? "Not set" : "Set")
                    .font(.system(size: 12))
                    .foregroundColor(.gray)
                if settings.duressSecret != nil && settings.http == nil {
                    Text("With no alert channel, the duress code calls your first contact, and the call shows on this watch.")
                        .font(.system(size: 11))
                        .foregroundColor(.orange)
                }
                if let secret = settings.secret {
                    Button(settings.duressSecret == nil ? "Set duress code" : "Change duress code") {
                        editing = .setDuress(current: secret)
                    }
                    .font(.system(size: 13))
                }
                if settings.duressSecret != nil {
                    Button("Remove duress code", role: .destructive) {
                        editing = .removeDuress
                    }
                    .font(.system(size: 13))
                }
            } header: {
                Text("Duress code")
            }

            #if DEBUG
            Section {
                // A sheet, not a NavigationLink: this view has no navigation stack to push onto.
                Button("Clock probe") { showingClockProbe = true }
                    .font(.system(size: 13))
            } header: {
                Text("Debug")
            }
            #endif
        }
        .sheet(item: $editing) { mode in
            if let secret = settings.secret {
                CodeEditorView(mode: mode, gate: CodeGate(secret: secret, penalties: penalties)) { done in
                    switch mode {
                    case .changePin:
                        // Only the PIN: a duress code already set must survive a PIN change.
                        if let done { store.saveSecret(secret: done.secret) }
                    case .setDuress:
                        if let done { store.saveDuressSecret(secret: done.duress) }
                    case .removeDuress:
                        store.saveDuressSecret(secret: nil)
                    }
                    reload()
                }
            }
        }
        .sheet(isPresented: $editingMessage) {
            NavigationStack {
                AlertMessageView(store: store, onChanged: reload)
            }
        }
        .sheet(isPresented: $pickingContact) {
            ContactPickerView { contact in
                add(contact)
                pickingContact = false
            }
        }
        #if DEBUG
        .sheet(isPresented: $showingClockProbe) {
            NavigationStack { ClockProbeView() }
        }
        #endif
        .task { reach = await BreachScheduler.notificationReach() }
        // Re-read on return: notifications are turned on outside this app.
        .onChange(of: scenePhase) { _, phase in
            guard phase == .active else { return }
            Task { reach = await BreachScheduler.notificationReach() }
        }
    }

    @ViewBuilder
    private var notificationStatus: some View {
        switch reach {
        case nil:
            EmptyView()
        case .tapsWrist?:
            Text("On")
                .font(.system(size: 12))
                .foregroundColor(.gray)
        case .refused?:
            consequence("Off. \(Self.unnoticed)")
            // No button: after a refusal, watchOS never shows the permission prompt again.
            Text("Turn them on for Halotap in notification settings.")
                .font(.system(size: 11))
                .foregroundColor(.gray)
        case .silent?:
            consequence("Alerts are off. \(Self.unnoticed)")
        case .unanswered?:
            consequence("Not allowed yet. \(Self.unnoticed)")
            Button("Allow notifications") {
                Task { reach = await BreachScheduler.requestNotificationAuthorization() }
            }
            .font(.system(size: 13))
        }
    }

    private func consequence(_ text: String) -> some View {
        Text(text)
            .font(.system(size: 12))
            .foregroundColor(.red)
    }

    private static let unnoticed =
        "If Halotap is closed when time runs out, nothing will tell you to send the alert."

    private func add(_ contact: EmergencyContact) {
        guard !settings.contacts.contains(where: { $0.phoneNumber == contact.phoneNumber }) else {
            return
        }
        store.saveContacts(contacts: settings.contacts + [contact])
        reload()
    }

    private func remove(_ contact: EmergencyContact) {
        store.saveContacts(contacts: settings.contacts.filter { $0.phoneNumber != contact.phoneNumber })
        reload()
    }

    private func reload() {
        settings = store.load()
        onChanged()
    }
}
