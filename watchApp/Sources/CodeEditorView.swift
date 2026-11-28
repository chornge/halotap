import SwiftUI
import SharedLogic

/// Changing the PIN, or setting or removing a duress code, after first run. Asks for the current
/// PIN first, through `CodeGate`, then drives the same `PinSetupFlow` as setup, so a PIN change is
/// confirmed twice and a duress code matching the PIN is refused.
struct CodeEditorView: View {

    enum Mode: Identifiable {
        case changePin
        /// Carries the current secret so a new duress code can be checked against it.
        case setDuress(current: DisarmSecret)
        /// Needs no editor: done the moment the current PIN is entered.
        case removeDuress

        var id: String {
            switch self {
            case .changePin: return "pin"
            case .setDuress: return "duress"
            case .removeDuress: return "remove-duress"
            }
        }
    }

    let mode: Mode
    let gate: CodeGate
    /// Nil for `.removeDuress`, which chooses no new code.
    let onSaved: (PinSetupStateComplete?) -> Void

    @Environment(\.dismiss) private var dismiss
    @State private var flow: PinSetupFlow
    @State private var state: any PinSetupState
    @State private var entry = ""
    @State private var unlocked = false
    @State private var wrong = false
    @State private var wait = 0

    init(mode: Mode, gate: CodeGate, onSaved: @escaping (PinSetupStateComplete?) -> Void) {
        self.mode = mode
        self.gate = gate
        self.onSaved = onSaved

        let flow: PinSetupFlow
        switch mode {
        case .changePin, .removeDuress:
            flow = PinSetupFlow(pinLength: Int32(pinLength), askForDuress: false, existingSecret: nil)
        case .setDuress(let current):
            flow = PinSetupFlow(pinLength: Int32(pinLength), askForDuress: true, existingSecret: current)
        }
        _flow = State(initialValue: flow)
        _state = State(initialValue: flow.state)
    }

    var body: some View {
        ZStack {
            Color.black.ignoresSafeArea()
            if unlocked {
                PinKeypad(
                    entry: entry,
                    caption: caption,
                    captionTint: isProblem ? .red : .gray,
                    onDigit: append,
                    onBackspace: { entry = String(entry.dropLast()) }
                )
            } else {
                // Mirrors the alert screen's stand-down entry, wait included: both spend one penalty.
                PinKeypad(
                    entry: entry,
                    caption: wait > 0 ? "Wait \(wait)s" : wrong ? "Wrong PIN" : "Current PIN",
                    captionTint: wait > 0 || wrong ? .red : .gray,
                    onDigit: enterCurrent,
                    onBackspace: { entry = String(entry.dropLast()) }
                )
                .task {
                    while !unlocked && !Task.isCancelled {
                        let left = gate.waitMillis(nowMillis: AppClock.nowMillis())
                        wait = Int((Double(left) / 1000).rounded(.up))
                        try? await Task.sleep(for: .milliseconds(200))
                    }
                }
            }
        }
    }

    private func enterCurrent(_ digit: Character) {
        // Swallowed during the wait, so a code typed early cannot spend the next attempt.
        guard wait == 0 else { return }
        entry.append(digit)
        guard entry.count >= pinLength else { return }

        let opened = gate.unlock(entry: entry, nowMillis: AppClock.nowMillis())
        entry = ""
        wrong = !opened
        guard opened else { return }

        if case .removeDuress = mode {
            onSaved(nil)
            dismiss()
        } else {
            unlocked = true
        }
    }

    private var isProblem: Bool {
        (state as? PinSetupStateChoosePin)?.afterMismatch == true ||
            (state as? PinSetupStateChooseDuress)?.sameAsPin == true
    }

    private var caption: String {
        if let choose = state as? PinSetupStateChoosePin {
            return choose.afterMismatch ? "Did not match. Start again" : "New PIN"
        }
        if let duress = state as? PinSetupStateChooseDuress {
            return duress.sameAsPin ? "Must differ from your PIN" : "New duress code"
        }
        if state is PinSetupStateConfirmPin { return "Enter it again" }
        return ""
    }

    private func append(_ digit: Character) {
        entry.append(digit)
        guard entry.count >= pinLength else { return }

        let completed = entry
        entry = ""
        state = flow.submit(entry: completed)

        if let done = state as? PinSetupStateComplete {
            onSaved(done)
            dismiss()
        }
    }
}
