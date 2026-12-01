import SwiftUI
import SharedLogic

/// Asks for the PIN before anything private is shown. The gate shares the alert screen's
/// penalties, so guessing here is no cheaper than there.
struct CurrentPinView: View {
    let gate: CodeGate
    let onOpened: (CodeGateResult) -> Void

    @State private var entry = ""
    @State private var wrong = false
    @State private var wait = 0

    var body: some View {
        ZStack {
            Color.black.ignoresSafeArea()
            PinKeypad(
                entry: entry,
                caption: wait > 0 ? "Wait \(wait)s" : wrong ? "Wrong PIN" : "Current PIN",
                captionTint: wait > 0 || wrong ? .red : .gray,
                onDigit: enter,
                onBackspace: { entry = String(entry.dropLast()) }
            )
        }
        .task {
            while !Task.isCancelled {
                let left = gate.waitMillis(nowMillis: AppClock.nowMillis())
                wait = Int((Double(left) / 1000).rounded(.up))
                try? await Task.sleep(for: .milliseconds(200))
            }
        }
    }

    private func enter(_ digit: Character) {
        // Swallowed, not queued: a code typed early would spend the next attempt.
        guard wait == 0 else { return }
        entry.append(digit)
        guard entry.count >= pinLength else { return }

        let result = gate.unlock(entry: entry, nowMillis: AppClock.nowMillis())
        entry = ""
        wrong = result == .refused
        if !wrong { onOpened(result) }
    }
}
