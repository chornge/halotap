import SwiftUI

let pinLength = 4

/// The digit pad, shared by disarming and by setup.
struct PinKeypad: View {
    let entry: String
    let caption: String
    let captionTint: Color
    /// Only while choosing a code: disarming can happen in front of other people.
    var showsDigits = false
    /// The disarm window left, 1.0 down to 0.0; nil where there is no deadline.
    var remainingFraction: (() -> Double)?
    let onDigit: (Character) -> Void
    let onBackspace: () -> Void

    var body: some View {
        VStack(spacing: 3) {
            Text((showsDigits ? entry : String(repeating: "●", count: entry.count))
                .padding(toLength: pinLength, withPad: "·", startingAt: 0))
                .font(.system(size: 18, weight: .bold).monospacedDigit())
                .foregroundColor(.orange)
                .accessibilityIdentifier("pinEntry")

            if let remainingFraction {
                // Redrawn from the clock, not animated, so the bar cannot drift from the real
                // deadline. 20fps is smooth enough for the drain.
                TimelineView(.animation(minimumInterval: 1.0 / 20.0)) { _ in
                    CountdownBar(fraction: remainingFraction())
                }
            }

            Text(caption)
                .font(.system(size: 10))
                .foregroundColor(captionTint)
                .multilineTextAlignment(.center)

            GeometryReader { geometry in
                let height = max(0, (geometry.size.height - 3 * Self.spacing) / 4)
                VStack(spacing: Self.spacing) {
                    ForEach(["123", "456", "789"], id: \.self) { row in
                        HStack(spacing: Self.spacing) {
                            ForEach(Array(row), id: \.self) { digit in
                                key(String(digit), height: height) { onDigit(digit) }
                            }
                        }
                    }
                    HStack(spacing: Self.spacing) {
                        Color.clear
                        key("0", height: height) { onDigit("0") }
                        key("⌫", height: height, action: onBackspace)
                            .padding(.trailing, 22)
                    }
                }
            }
            .ignoresSafeArea(edges: .bottom)
        }
    }

    private static let spacing: CGFloat = 4

    private func key(_ label: String, height: CGFloat, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Text(label)
                .font(.system(size: 18))
                .foregroundColor(.white)
                .frame(maxWidth: .infinity)
                .frame(height: height)
                .background(Color(white: 0.12), in: Capsule())
                .contentShape(Capsule())
        }
        .buttonStyle(.plain)
    }
}

/// Deliberately a bar, not a seconds count: a length is easier to take in at a glance.
private struct CountdownBar: View {
    let fraction: Double

    private static let lowTime = 0.3

    var body: some View {
        GeometryReader { geometry in
            ZStack(alignment: .leading) {
                Capsule().fill(Color(white: 0.12))
                Capsule()
                    .fill(fraction > Self.lowTime ? Color.orange : Color.red)
                    .frame(width: geometry.size.width * min(max(fraction, 0), 1))
            }
        }
        .frame(width: 88, height: 4)
    }
}
