import KmpeerSample
import SwiftUI

struct PhoneView: View {
    @ObservedObject var phone: PhoneModel

    var body: some View {
        NavigationStack {
            Form {
                Section("Units") {
                    Picker("Units", selection: Binding(
                        get: { phone.settings.units.wire },
                        set: { wire in phone.choose(units: Units.entries.first { $0.wire == wire }) }
                    )) {
                        ForEach(Units.entries, id: \.wire) { Text($0.wire).tag($0.wire) }
                    }
                    .pickerStyle(.segmented)
                }
                Section("Accent") {
                    HStack(spacing: 16) {
                        ForEach(Accent.entries, id: \.wire) { accent in
                            Circle()
                                .fill(Color(argb: accent.argb))
                                .frame(width: 34, height: 34)
                                .overlay(Circle().stroke(.primary, lineWidth: accent == phone.settings.accent ? 3 : 0))
                                .onTapGesture { phone.choose(accent: accent) }
                        }
                    }
                }
                Section("Account") {
                    if let session = phone.session {
                        Text("\(session.name) ✓")
                    } else {
                        Button("Sign in") { phone.signIn(as: "Ada") }
                    }
                }
                Section("From your watch") {
                    if let workout = phone.workout {
                        Text("Workout").font(.headline)
                        Text(workout.describe(units: phone.settings.units))
                    } else {
                        Text("waiting for the watch…").foregroundStyle(.secondary)
                    }
                }
            }
            .tint(Color(argb: phone.settings.accent.argb))
            .navigationTitle("Settings")
        }
    }
}

extension Color {
    init(argb: Int64) {
        self.init(
            red: Double((argb >> 16) & 0xFF) / 255,
            green: Double((argb >> 8) & 0xFF) / 255,
            blue: Double(argb & 0xFF) / 255
        )
    }
}
