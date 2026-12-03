import XCTest
import SharedLogic
@testable import Halotap

/// The restart check that stands in for Wear OS's boot receiver.
final class BootSessionTests: XCTestCase {

    private let suite = "BootSessionTests"
    private var defaults: UserDefaults!
    private var markers: UserDefaultsArmedMarkerStore!
    private var tokens: UserDefaultsBreachTokens!

    override func setUp() {
        super.setUp()
        defaults = UserDefaults(suiteName: suite)
        defaults.removePersistentDomain(forName: suite)
        markers = UserDefaultsArmedMarkerStore(defaults: defaults)
        tokens = UserDefaultsBreachTokens(defaults: defaults)
        markers.save(sinceMillis: KotlinLong(value: 1_000))
        tokens.open(token: 11_000)
        tokens.markHandled(token: 9_000)
    }

    override func tearDown() {
        defaults.removePersistentDomain(forName: suite)
        super.tearDown()
    }

    private func launch(bootID: String?) {
        BootSession.clearIfRestarted(defaults: defaults, markers: markers, tokens: tokens, currentID: bootID)
    }

    func testARestartClearsTheHoldAndTheOpenBreach() {
        launch(bootID: "first")
        launch(bootID: "second")

        XCTAssertNil(markers.load())
        XCTAssertEqual(tokens.openToken(), 0)
        XCTAssertEqual(tokens.handledToken(), 9_000)
    }

    func testRelaunchingWithinOneBootClearsNothing() {
        launch(bootID: "first")
        launch(bootID: "first")

        XCTAssertEqual(markers.load()?.int64Value, 1_000)
        XCTAssertEqual(tokens.openToken(), 11_000)
    }

    func testTheFirstLaunchWithNoRecordClearsNothing() {
        launch(bootID: "first")

        XCTAssertEqual(markers.load()?.int64Value, 1_000)
        XCTAssertEqual(tokens.openToken(), 11_000)
    }

    func testAnUnknownBootClearsNothing() {
        launch(bootID: "first")
        launch(bootID: nil)
        launch(bootID: "first")

        XCTAssertEqual(markers.load()?.int64Value, 1_000)
        XCTAssertEqual(tokens.openToken(), 11_000)
    }

    func testTheRunningBootHasOneIdentifier() {
        let id = BootSession.currentID()

        XCTAssertNotNil(id)
        XCTAssertEqual(id, BootSession.currentID())
    }
}
