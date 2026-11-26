import SwiftUI
import WidgetKit

/// One tap from the watch face to the hold screen.
///
/// The app was only reachable by finding its icon, which on a watch means scrolling a grid in
/// the dark at the moment somebody has decided to walk home a different way. A complication
/// sits on the face itself. It is the difference between the app being used and the app being
/// the thing you wish you had opened.
///
/// **It deliberately shows no state.** A complication reading ON WATCH would be the most
/// useful thing on that face and the most dangerous. WidgetKit decides when a timeline is
/// reloaded and budgets how often, so the only thing this could honestly promise is that its
/// text was true at some point. A face claiming a session is live when it ended twenty minutes
/// ago is a lie exactly where somebody would rely on it, and they would have no way to tell.
/// The app itself is the only honest answer to "am I covered", so this exists to get there.
///
/// That is why the timeline is a single entry with a `.never` reload policy: there is nothing
/// to refresh, because nothing here is a fact about the session. The Wear OS tile is built the
/// same way and for the same reason.
///
/// Tapping launches the containing app, which is WidgetKit's default for a complication with
/// no `widgetURL`. Nothing is deep-linked on purpose: the app decides what to show based on
/// whether it is set up and whether a hold was interrupted, and a link that jumped past that
/// could land somebody on the wrong screen.
@main
struct HalotapComplication: Widget {

    var body: some WidgetConfiguration {
        StaticConfiguration(kind: "com.halotap.app.watch.complication.launcher", provider: Once()) { _ in
            Face()
                // Required from watchOS 10. Clear rather than a colour, so the complication
                // takes the tint of whatever face it is placed on instead of fighting it.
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

/// A timeline of exactly one entry that never expires.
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
        // `.never`, because there is nothing here that could become untrue. Asking WidgetKit
        // to reload a constant would spend a refresh budget that this app has no use for.
        completion(Timeline(entries: [Moment(date: .now)], policy: .never))
    }
}

/// What the face shows, which depends only on how much room the family gives.
private struct Face: View {

    @Environment(\.widgetFamily) private var family

    var body: some View {
        switch family {
        case .accessoryInline:
            // A single line shared with the date and whatever else sits up there.
            Text("Halotap")
        case .accessoryRectangular:
            VStack(alignment: .leading, spacing: 2) {
                Text("HALOTAP").font(.headline)
                Text("Tap to arm").font(.caption2)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
        default:
            // Circular and corner both get the symbol alone. A raised hand is the gesture the
            // app is built on, and it reads at that size where any word would not.
            Image(systemName: "hand.raised.fill")
                .font(.title3)
        }
    }
}
