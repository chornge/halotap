import SwiftUI
import SharedLogic

/// The PIN, the duress code and the last alert, behind the PIN: the last alert or a duress code
/// would tell whoever forced a duress disarm that it was one. The duress code opens a decoy that
/// shows neither and saves nothing.
struct SecurityView: View {
    let store: SettingsStore
    let onChanged: () -> Void

    @State private var access: CodeGateResult?
    @State private var settings: HalotapSettings
    @State private var lastAlert: AlertRecord?
    @State private var editing: CodeEditorView.Mode?
    @State private var saveFailed = false
    private let penalties = UserDefaultsStandDownPenaltyStore(defaults: .standard)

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

    private var decoy: Bool { access == .decoy }

    var body: some View {
        if access == nil, let secret = settings.secret {
            CurrentPinView(
                gate: CodeGate(secret: secret, duressSecret: settings.duressSecret, penalties: penalties)
            ) { access = $0 }
        } else {
            unlocked
        }
    }

    private var unlocked: some View {
        let duressSet = settings.duressSecret != nil && !decoy
        // In a decoy, the code the person forcing it believes is the PIN.
        let shownSecret = decoy ? settings.duressSecret : settings.secret

        return List {
            if saveFailed {
                Text("Could not save the code. Nothing was changed.")
                    .font(.system(size: 11))
                    .foregroundColor(.red)
            }
            Section {
                if let alert = lastAlert, !decoy {
                    Text(Self.whenFormatter.string(
                        from: Date(timeIntervalSince1970: Double(alert.occurredAtMillis) / 1000)
                    ))
                    .font(.system(size: 13))
                    Text(alert.detail.isEmpty ? "Alert raised" : alert.detail)
                        .font(.system(size: 11))
                        .foregroundColor(.gray)
                } else {
                    Text("No alerts yet")
                        .font(.system(size: 12))
                        .foregroundColor(.gray)
                }
            } header: {
                Text("Last alert")
            }

            Section {
                Button("Change PIN") { editing = .changePin }
                    .font(.system(size: 13))
            } header: {
                Text("Disarm PIN")
            }

            Section {
                Text(duressSet ? "Set" : "Not set")
                    .font(.system(size: 12))
                    .foregroundColor(.gray)
                if duressSet && settings.http == nil {
                    Text("With no alert channel, the duress code calls your first contact, and the call shows on this watch.")
                        .font(.system(size: 11))
                        .foregroundColor(.orange)
                }
                if let current = shownSecret {
                    Button(duressSet ? "Change duress code" : "Set duress code") {
                        editing = .setDuress(current: current)
                    }
                    .font(.system(size: 13))
                }
                if duressSet {
                    Button("Remove duress code", role: .destructive) {
                        saveFailed = !store.saveDuressSecret(secret: nil)
                        reload()
                    }
                    .font(.system(size: 13))
                }
            } header: {
                Text("Duress code")
            }
        }
        .sheet(item: $editing) { mode in
            CodeEditorView(mode: mode) { done in
                guard !decoy else { return }
                switch mode {
                case .changePin:
                    // Only the PIN: a duress code already set must survive a PIN change.
                    saveFailed = !store.saveSecret(secret: done.secret)
                case .setDuress:
                    saveFailed = !store.saveDuressSecret(secret: done.duress)
                }
                reload()
            }
        }
    }

    private func reload() {
        settings = store.load()
        onChanged()
    }
}
