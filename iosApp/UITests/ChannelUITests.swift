import XCTest

/// The iPhone app's one screen, on a simulator that may have no paired watch.
final class ChannelUITests: XCTestCase {

    private let timeout: TimeInterval = 30
    private var app: XCUIApplication!

    override func setUp() {
        super.setUp()
        continueAfterFailure = false
    }

    func testAFreshInstallHasNoChannel() {
        launch(reset: true)

        XCTAssertTrue(segment("None").isSelected, "a fresh install already had a channel")
        expect("No channel saved.")
    }

    func testAWebhookThatIsNotHttpsIsRefused() {
        launch(reset: true)
        segment("Webhook").tap()
        type("http://example.test/hook", into: app.textFields["https://"])

        app.buttons["Save and send to watch"].tap()

        expect("A webhook URL must be https")
    }

    func testTwilioNeedsEveryField() {
        launch(reset: true)
        segment("Twilio").tap()
        type("AC0123", into: app.textFields["Account SID"])

        app.buttons["Save and send to watch"].tap()

        expect("Twilio needs an auth token")
    }

    func testASavedWebhookIsStillThereAfterARelaunch() {
        launch(reset: true)
        segment("Webhook").tap()
        let url = "https://example.test/hook"
        let field = app.textFields["https://"]
        type(url, into: field)
        XCTAssertEqual(field.value as? String, url, "the URL was not typed in full")

        app.buttons["Save and send to watch"].tap()

        // Which one depends on whether this simulator has a paired watch.
        let saved = NSPredicate(format: "label BEGINSWITH 'Saved' OR label == 'On your Apple Watch.'")
        XCTAssertTrue(
            app.staticTexts.matching(saved).firstMatch.waitForExistence(timeout: timeout),
            "the screen never said the channel was saved"
        )

        app.terminate()
        launch(reset: false)

        XCTAssertTrue(segment("Webhook").isSelected, "the saved channel did not survive a relaunch")
        XCTAssertEqual(app.textFields["https://"].value as? String, url)
    }

    private func launch(reset: Bool) {
        app = XCUIApplication()
        app.launchArguments = reset ? ["uiTestReset"] : []
        app.launch()
    }

    private func segment(_ label: String) -> XCUIElement {
        let button = app.segmentedControls.buttons[label]
        XCTAssertTrue(button.waitForExistence(timeout: timeout), "no \(label) segment")
        return button
    }

    private func type(_ text: String, into field: XCUIElement) {
        XCTAssertTrue(field.waitForExistence(timeout: timeout), "no \(field) on screen")
        field.tap()
        let focused = XCTNSPredicateExpectation(
            predicate: NSPredicate(format: "hasKeyboardFocus == true"),
            object: field
        )
        XCTAssertEqual(
            XCTWaiter.wait(for: [focused], timeout: timeout),
            .completed,
            "\(field) never took the keyboard"
        )
        field.typeText(text)
    }

    private func expect(_ label: String) {
        XCTAssertTrue(
            app.staticTexts[label].waitForExistence(timeout: timeout),
            "\"\(label)\" never appeared"
        )
    }
}
