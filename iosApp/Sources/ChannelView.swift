import SwiftUI

/// The one screen: which channel, its details, and whether it reached the watch.
struct ChannelView: View {

    @ObservedObject var model: ChannelModel

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    Picker("Channel", selection: $model.kind) {
                        ForEach(ChannelModel.Kind.allCases) { Text($0.rawValue).tag($0) }
                    }
                    .pickerStyle(.segmented)
                } footer: {
                    Text("Without a channel, a breach on your Apple Watch can only call one contact, and watchOS asks you to tap Call first. With one, the alert also goes to your webhook, or Twilio texts every contact.")
                }

                switch model.kind {
                case .none:
                    EmptyView()
                case .webhook:
                    Section {
                        TextField("https://", text: $model.url)
                            .keyboardType(.URL)
                            .textContentType(.URL)
                            .textInputAutocapitalization(.never)
                            .autocorrectionDisabled()
                    } header: {
                        Text("Webhook URL")
                    } footer: {
                        Text("Halotap POSTs a JSON description of the breach here. HTTPS only.")
                    }
                case .twilio:
                    Section {
                        TextField("Account SID", text: $model.accountSid)
                            .textInputAutocapitalization(.never)
                            .autocorrectionDisabled()
                        SecureField("Auth token", text: $model.authToken)
                        TextField("From number", text: $model.fromNumber)
                            .keyboardType(.phonePad)
                    } header: {
                        Text("Your Twilio account")
                    } footer: {
                        Text("One SMS to each contact on the watch, sent from your own account.")
                    }
                }

                Section {
                    Button("Save and send to watch", action: model.save)
                    if let problem = model.problem {
                        Text(problem).foregroundStyle(.red)
                    }
                } footer: {
                    Text(model.status)
                }

                Section {
                    EmptyView()
                } footer: {
                    Text("This is all the iPhone app does. Contacts, your alert message, your PIN and your duress code are set on the watch, and this app never receives them.")
                }

                Section {
                    LabeledContent("Version", value: Self.version)
                }
            }
            .navigationTitle("Halotap")
        }
    }

    private static let version =
        Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "unknown"
}
