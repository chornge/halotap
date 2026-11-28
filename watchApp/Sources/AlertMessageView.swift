import SwiftUI
import SharedLogic

/// Editing what the contacts are told, on the watch itself.
///
/// Wear OS receives this from the phone, which has a keyboard. On Apple Watch the watch is the
/// only writer -- the iPhone app owns the alert channel and nothing else, so the message cannot
/// be written in two places -- so it has to be enterable here: dictation and Scribble are how a
/// sentence gets entered. Slow, but this is set once and rarely changed, and the alternative on this
/// platform is not offering it.
///
/// The preview is not decoration. A duress breach appends its warning whatever the user wrote,
/// and that has to be visible here rather than discovered by the person who receives it.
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

    /// What would actually be stored, which is what the preview below has to be built from.
    private var sanitized: String? {
        BreachMessages.shared.sanitize(custom: draft)
    }

    var body: some View {
        List {
            Section {
                TextField("Your message", text: $draft, axis: .vertical)
                    .font(.system(size: 14))
                // Dictation can run long without the user noticing, and `sanitize` trims to
                // fit. Trimming in silence would mean sending half a sentence in the one
                // moment it matters, so the count turns red and the preview below shows
                // exactly what survives.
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
