import XCTest

class HalotapUITestCase: XCTestCase {

    /// Generous on purpose: a cold CI machine is far slower than a warm laptop.
    let timeout: TimeInterval = 30

    let pin = "2468"
    let duress = "1357"
    let wrongPin = "9999"

    private(set) var app: XCUIApplication!
    private var slowMotion = false

    override func setUp() {
        super.setUp()
        continueAfterFailure = false
    }

    /// Launches an app that has never been set up. A test that types a PIN during a challenge or
    /// reads the disarm confirmation needs `slowMotion`: XCUITest is too slow for real timings.
    @discardableResult
    func launchFreshApp(slowMotion: Bool = false) -> XCUIApplication {
        self.slowMotion = slowMotion
        app = launchApp(reset: true)
        return app
    }

    /// Relaunches, keeping everything the app has already stored.
    @discardableResult
    func relaunch() -> XCUIApplication {
        app.terminate()
        app = launchApp(reset: false)
        return app
    }

    private func launchApp(reset: Bool) -> XCUIApplication {
        let app = XCUIApplication()
        app.launchArguments =
            (reset ? ["uiTestReset"] : []) + (slowMotion ? ["uiTestSlowMotion"] : [])
        app.launch()
        return app
    }

    func tapKeys(_ digits: String, file: StaticString = #filePath, line: UInt = #line) {
        for digit in digits {
            let key = app.buttons[String(digit)]
            XCTAssertTrue(
                key.waitForExistence(timeout: timeout),
                "no \(digit) key on screen",
                file: file,
                line: line
            )
            XCTAssertTrue(pinDots.exists, "no PIN dots on screen", file: file, line: line)
            let before = pinDots.label
            key.tap()
            // A cold simulator now and then drops a tap. Tapping again is safe only because the
            // dots show the first one never arrived.
            if !registered(since: before) {
                key.tap()
                XCTAssertTrue(
                    registered(since: before),
                    "the \(digit) key never registered, tapped twice",
                    file: file,
                    line: line
                )
            }
        }
    }

    private var pinDots: XCUIElement {
        app.staticTexts.matching(NSPredicate(format: "label MATCHES %@", "[●·]+")).firstMatch
    }

    private func registered(since dots: String) -> Bool {
        let moved = XCTNSPredicateExpectation(
            predicate: NSPredicate(format: "exists == false OR label != %@", dots),
            object: pinDots
        )
        return XCTWaiter.wait(for: [moved], timeout: 5) == .completed
    }

    /// Walks first-run setup, which is the only way to give the app a PIN from outside it.
    func completeSetup(duress: String?, file: StaticString = #filePath, line: UInt = #line) {
        expect("Choose a PIN", file: file, line: line)
        tapKeys(pin, file: file, line: line)
        expect("Enter it again", file: file, line: line)
        tapKeys(pin, file: file, line: line)

        expect("Duress code?", file: file, line: line)
        if let duress {
            app.buttons["Set"].tap()
            expect("Choose a duress code", file: file, line: line)
            tapKeys(duress, file: file, line: line)
        } else {
            app.buttons["Skip"].tap()
        }
        expect("HOLD", file: file, line: line)
    }

    func armAndLetGo(file: StaticString = #filePath, line: UInt = #line) {
        expect("HOLD", file: file, line: line)
        app.staticTexts["HOLD"].press(forDuration: 0.8)
    }

    func expect(_ label: String, file: StaticString = #filePath, line: UInt = #line) {
        XCTAssertTrue(
            app.staticTexts[label].waitForExistence(timeout: timeout),
            "\"\(label)\" never appeared",
            file: file,
            line: line
        )
    }

    /// Whether a label can be reached on a scrollable screen. A watchOS `List` is lazy: rows below
    /// the fold are absent from the accessibility tree until scrolled to.
    ///
    /// Scrolls until the label or `landmark` (a row always further down) appears, not a fixed
    /// number of turns, which silently stops short once a section is added above the target.
    /// The Digital Crown in small steps, not a swipe, which can carry a short section past unseen.
    func canReach(_ label: String, knownToSitBelowIt landmark: String, maxSteps: Int = 40) -> Bool {
        for _ in 0..<maxSteps {
            if app.staticTexts[label].exists { return true }
            // Checked second, so a screen showing both still answers yes.
            if app.staticTexts[landmark].exists { return false }
            XCUIDevice.shared.rotateDigitalCrown(delta: 0.5)
        }
        return app.staticTexts[label].exists
    }

    /// Waits for several labels to be on screen at the same moment, in one polled query: the
    /// disarm confirmation clears itself quickly, so a wait per label could miss the later ones.
    func expectTogether(_ labels: [String], file: StaticString = #filePath, line: UInt = #line) {
        let query = app.staticTexts.matching(NSPredicate(format: "label IN %@", labels))
        expectation(for: NSPredicate(format: "count == %d", labels.count), evaluatedWith: query)
        waitForExpectations(timeout: timeout) { error in
            XCTAssertNil(
                error,
                "\(labels) were never on screen together",
                file: file,
                line: line
            )
        }
    }
}
