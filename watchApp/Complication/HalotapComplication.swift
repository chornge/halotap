import SwiftUI
import WidgetKit

/// One tap from the watch face into the app.
///
/// Deliberately shows no session state: WidgetKit decides when timelines reload, so the face
/// could claim a session is live long after it ended. Hence one entry that never reloads, and
/// no `widgetURL`, so the app itself decides which screen to show.
@main
struct HalotapComplication: Widget {

    var body: some WidgetConfiguration {
        StaticConfiguration(kind: "com.halotap.app.watch.complication.launcher", provider: Once()) { _ in
            Face()
                // Required from watchOS 10. Clear, so the complication takes the face's tint.
                .containerBackground(.clear, for: .widget)
        }
        .configurationDisplayName("Halotap")
        .description("Open Halotap from the watch face.")
        .supportedFamilies([
            .accessoryCircular,
            .accessoryCorner,
            .accessoryRectangular,
            .accessoryInline,
        ])
    }
}

private struct Once: TimelineProvider {

    struct Moment: TimelineEntry {
        let date: Date
    }

    func placeholder(in context: Context) -> Moment {
        Moment(date: .now)
    }

    func getSnapshot(in context: Context, completion: @escaping (Moment) -> Void) {
        completion(Moment(date: .now))
    }

    func getTimeline(in context: Context, completion: @escaping (Timeline<Moment>) -> Void) {
        completion(Timeline(entries: [Moment(date: .now)], policy: .never))
    }
}

private struct Face: View {

    @Environment(\.widgetFamily) private var family

    var body: some View {
        switch family {
        case .accessoryInline:
            Text("Halotap")
        case .accessoryRectangular:
            VStack(alignment: .leading, spacing: 2) {
                Text("HALOTAP").font(.headline)
                Text("Tap to arm").font(.caption2)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
        default:
            Image(systemName: "hand.raised.fill")
                .font(.title3)
        }
    }
}
