import SwiftUI
import SharedLogic

/// Edits what contacts are told; on Apple Watch the watch is the message's only writer.
/// The preview shows the warning a duress breach appends to whatever the user wrote.
struct AlertMessageView: View {
    let store: SettingsStore
    let onChanged: () -> Void

    @Environment(\.dismiss) private var dismiss
    @State private var draft: String

    private static let previews: [(label: String, reason: BreachReason)] = [
        ("If the code is wrong", .wrongSecret),
        ("If no code is entered in time", .deadlinePassed),
        ("If the duress code is entered", .duress),
    ]

    init(store: SettingsStore, onChanged: @escaping () -> Void) {
        self.store = store
        self.onChanged = onChanged
        _draft = State(initialValue: store.load().alertMessage ?? "")
    }

    private var limit: Int { Int(BreachMessages.shared.MAX_CUSTOM_LENGTH) }

    /// What would be stored; the preview must be built from this, not the raw draft.
    private var sanitized: String? {
        BreachMessages.shared.sanitize(custom: draft)
    }

    var body: some View {
        List {
            Section {
                TextField("Your message", text: $draft, axis: .vertical)
                    .font(.system(size: 14))
                // `sanitize` trims to fit: the count turns red and the preview shows what survives.
                Text("\(draft.count) / \(limit)")
                    .font(.system(size: 10))
                    .foregroundColor(draft.count > limit ? .red : .gray)
            } header: {
                Text("Alert message")
            } footer: {
                Text("""
                    Empty uses the built-in wording. Say what the app cannot know: your name, \
                    where you usually walk, who to call first.
                    """)
                    .font(.system(size: 10))
            }

            Section {
                ForEach(Self.previews, id: \.label) { row in
                    VStack(alignment: .leading, spacing: 2) {
                        Text(row.label)
                            .font(.system(size: 10))
                            .foregroundColor(.gray)
                        Text(BreachMessages.shared.forBreach(
                            reason: row.reason,
                            custom: sanitized
                        ))
                        .font(.system(size: 11))
                    }
                }
            } header: {
                Text("What gets sent")
            }

            Section {
                Button("Save") { save(sanitized) }
                    .font(.system(size: 13))
                Button("Use default") {
                    draft = ""
                    save(nil)
                }
                .font(.system(size: 13))
                .disabled(store.load().alertMessage == nil)
            }
        }
    }

    private func save(_ message: String?) {
        store.saveAlertMessage(message: message)
        onChanged()
        dismiss()
    }
}
