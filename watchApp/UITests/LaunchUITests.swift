import XCTest

/// Spike: does watchOS actually run XCUITest? XCUIAutomation.framework ships for the watch
/// simulator with no unavailable annotations, which contradicts the long-standing rule that
/// watchOS has unit tests but no UI tests.
final class LaunchUITests: XCTestCase {
    func testTheAppReachesTheForeground() {
        let app = XCUIApplication()
        app.launch()
        XCTAssertTrue(app.wait(for: .runningForeground, timeout: 60))
    }
}
