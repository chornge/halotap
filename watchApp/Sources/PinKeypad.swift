import SwiftUI

let pinLength = 4

/// The digit pad, shared by disarming and by setup.
struct PinKeypad: View {
    let entry: String
    let caption: String
    let captionTint: Color
    /// The disarm window left, 1.0 down to 0.0; nil where there is no deadline.
    var remainingFraction: (() -> Double)?
    let onDigit: (Character) -> Void
    let onBackspace: () -> Void

    var body: some View {
        VStack(spacing: 3) {
            Text(String(repeating: "●", count: entry.count)
                .padding(toLength: pinLength, withPad: "·", startingAt: 0))
                .font(.system(size: 18, weight: .bold))
                .foregroundColor(.orange)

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

            ForEach(["123", "456", "789"], id: \.self) { row in
                HStack(spacing: 4) {
                    ForEach(Array(row), id: \.self) { digit in
                        key(String(digit)) { onDigit(digit) }
                    }
                }
            }
            HStack(spacing: 4) {
                key("0") { onDigit("0") }
                key("⌫", action: onBackspace)
            }
        }
    }

    private func key(_ label: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Text(label)
                .font(.system(size: 15))
                .foregroundColor(.white)
                .frame(width: 32, height: 28)
        }
        .buttonStyle(.plain)
        .background(Color(white: 0.12))
        .clipShape(Capsule())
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
