import KmpeerSample
import SwiftUI

@main
struct WatchApp: App {
    @StateObject private var watch = WatchModel()

    var body: some Scene {
        WindowGroup { WatchView(watch: watch) }
    }
}

@MainActor
final class WatchModel: ObservableObject {
    @Published private(set) var settings = SampleSettings(units: .km, accent: .blue)
    @Published private(set) var session: Session?
    @Published private(set) var finished: Workout?

    private let link = SessionLink()

    init() {
        // On the main queue, which kmpeer calls back on.
        Kmpeer.shared.start { [weak self] path, payload in
            MainActor.assumeIsolated { self?.take(path, payload) }
        }
        Task { await catchUp() }
        if UserDefaults.standard.bool(forKey: "finishWorkout") { finish() }
    }

    func finish() {
        let workout = Workout(minutes: 32, kilometers: 5.15)
        finished = workout
        Task {
            do {
                try await link.publish(path: Paths.shared.WORKOUT, payload: workout.toPayload())
                NSLog("KmpeerSample: published %@", Paths.shared.WORKOUT)
            } catch {
                NSLog("KmpeerSample: could not publish: %@", error.localizedDescription)
            }
        }
    }

    private func catchUp() async {
        for path in [Paths.shared.SETTINGS, Paths.shared.SESSION] {
            if let held = try? await link.received(path: path).first { take(path, held) }
        }
    }

    private func take(_ path: String, _ payload: [String: Any]) {
        switch path {
        case Paths.shared.SETTINGS:
            settings = SampleSettings.companion.from(payload: payload)
            NSLog("KmpeerSample: received %@: units=%@ accent=%@", path, settings.units.wire, settings.accent.wire)
        case Paths.shared.SESSION:
            session = Session.companion.from(payload: payload)
            NSLog("KmpeerSample: received %@: %@", path, session?.name ?? "signed out")
        default:
            break
        }
    }
}

struct WatchView: View {
    @ObservedObject var watch: WatchModel

    var body: some View {
        let accent = Color(argb: watch.settings.accent.argb)
        VStack(spacing: 8) {
            if let workout = watch.finished {
                Text("Workout done").foregroundStyle(accent)
                Text(workout.describe(units: watch.settings.units)).font(.headline)
            } else {
                Button("Finish workout") { watch.finish() }.tint(accent)
            }
            Text(watch.session.map { "✓ Signed in · \($0.name)" } ?? "Not signed in")
                .font(.footnote)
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
