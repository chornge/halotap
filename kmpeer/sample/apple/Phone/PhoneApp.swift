import KmpeerSample
import SwiftUI

@main
struct PhoneApp: App {
    @StateObject private var phone = PhoneModel()

    var body: some Scene {
        WindowGroup { PhoneView(phone: phone) }
    }
}

@MainActor
final class PhoneModel: ObservableObject {
    @Published private(set) var settings: SampleSettings
    @Published private(set) var session: Session?
    @Published private(set) var workout: Workout?

    private let link = SessionLink()
    private let saved = UserDefaults.standard

    init() {
        settings = SampleSettings.companion.from(payload: [
            "units": saved.string(forKey: "saved.units") ?? "",
            "accent": saved.string(forKey: "saved.accent") ?? "",
        ])
        session = Session.companion.from(payload: [
            "name": saved.string(forKey: "saved.name") ?? "",
            "token": saved.string(forKey: "saved.token") ?? "",
        ])
        // On the main queue, which kmpeer calls back on.
        Kmpeer.shared.start { [weak self] path, payload in
            guard path == Paths.shared.WORKOUT, let workout = Workout.companion.from(payload: payload) else {
                return
            }
            NSLog("KmpeerSample: received %@: %d min", path, workout.minutes)
            MainActor.assumeIsolated { self?.workout = workout }
        }
        Task { await catchUp() }
        follow(UserDefaults.standard)
    }

    func choose(units: Units? = nil, accent: Accent? = nil) {
        settings = SampleSettings(units: units ?? settings.units, accent: accent ?? settings.accent)
        saved.set(settings.units.wire, forKey: "saved.units")
        saved.set(settings.accent.wire, forKey: "saved.accent")
        send(Paths.shared.SETTINGS, settings.toPayload())
    }

    func signIn(as name: String) {
        let signedIn = Session(name: name, token: "sample-token")
        session = signedIn
        saved.set(signedIn.name, forKey: "saved.name")
        saved.set(signedIn.token, forKey: "saved.token")
        send(Paths.shared.SESSION, signedIn.toPayload())
    }

    private func catchUp() async {
        let held = try? await link.received(path: Paths.shared.WORKOUT)
        if let workout = held?.compactMap({ Workout.companion.from(payload: $0) }).first {
            NSLog("KmpeerSample: received %@: %d min", Paths.shared.WORKOUT, workout.minutes)
            self.workout = workout
        }
    }

    // The pair check drives the app through launch arguments instead of taps.
    private func follow(_ arguments: UserDefaults) {
        let units = Units.entries.first { $0.wire == arguments.string(forKey: "units") }
        let accent = Accent.entries.first { $0.wire == arguments.string(forKey: "accent") }
        if units != nil || accent != nil { choose(units: units, accent: accent) }
        if let name = arguments.string(forKey: "signIn") { signIn(as: name) }
    }

    private func send(_ path: String, _ payload: [String: Any]) {
        Task {
            do {
                try await link.publish(path: path, payload: payload)
                NSLog("KmpeerSample: published %@", path)
            } catch {
                NSLog("KmpeerSample: could not publish %@: %@", path, error.localizedDescription)
            }
        }
    }
}
