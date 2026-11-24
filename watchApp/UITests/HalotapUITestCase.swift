import XCTest

/// Common ground for the watch UI tests: an app that has genuinely never been set up.
///
/// XCUITest *does* run on watchOS, which is worth saying because for years it did not. The
/// suite is real: it launches the app, taps the keypad and reads what is on the screen.
///
/// Every test starts from `uiTestReset`, which is handled in `HalotapApp` under `#if DEBUG`.
/// The Keychain outlives deleting an app, so without it the second test to run would find the
/// PIN the first one chose and would be testing a different app from the one it describes.
class HalotapUITestCase: XCTestCase {

    /// Generous on purpose. These are the real screens on a simulated watch, and a cold CI
    /// machine is slower than a warm laptop by more than a little.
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

    /// Launches an app that has never been set up.
    ///
    /// `slowMotion` stretches the standby screen's timings, and any test that types a PIN
    /// during a challenge or reads the disarm confirmation needs it. XCUITest taps this
    /// simulator at about a second and a half per key and polls for an element about once a
    /// second, so at full speed four digits do not fit inside the ten-second window and the
    /// 600ms confirmation can pass between two looks. Those are the harness's limits, not the
    /// app's; the durations themselves are covered by the shared session tests and by the one
    /// test here that opens a challenge and never types into it.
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

    // MARK: - Driving the screens

    func tapKeys(_ digits: String, file: StaticString = #filePath, line: UInt = #line) {
        for digit in digits {
            let key = app.buttons[String(digit)]
            XCTAssertTrue(
                key.waitForExistence(timeout: timeout),
                "no \(digit) key on screen",
                file: file,
                line: line
            )
            key.tap()
        }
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

    /// Arms the watch and lets go, which is what opens the disarm challenge.
    func armAndLetGo(file: StaticString = #filePath, line: UInt = #line) {
        expect("HOLD", file: file, line: line)
        app.staticTexts["HOLD"].press(forDuration: 0.8)
    }

    // MARK: - Reading the screen

    func expect(_ label: String, file: StaticString = #filePath, line: UInt = #line) {
        XCTAssertTrue(
            app.staticTexts[label].waitForExistence(timeout: timeout),
            "\"\(label)\" never appeared",
            file: file,
            line: line
        )
    }

    /// Whether a label can be reached on a scrollable screen, scrolling to look for it.
    ///
    /// A watchOS `List` is lazy: a row below the fold is not in the accessibility tree at all,
    /// so asking whether a label exists without scrolling answers a question about scroll
    /// position rather than about the app.
    ///
    /// Scrolls until the label appears, or until `knownToSitBelowIt` does, that being a row
    /// which is always present and always further down. A fixed number of turns was the
    /// obvious thing and it was wrong twice over: it stops short the moment a section is
    /// inserted above what is being looked for, and the test that then fails is the one
    /// asserting presence while the one asserting *absence* quietly starts passing for the
    /// wrong reason. Adding the alert-message section did exactly that. A landmark below the
    /// target cannot drift in the same way.
    ///
    /// The Digital Crown rather than a swipe, and in small steps. A swipe moves most of a
    /// screenful at a time and carried a two-row section past between two looks, which is how
    /// a real alert record first read as a missing one.
    func canReach(_ label: String, knownToSitBelowIt landmark: String, maxSteps: Int = 40) -> Bool {
        for _ in 0..<maxSteps {
            if app.staticTexts[label].exists { return true }
            // Checked second, so a screen showing both still answers yes.
            if app.staticTexts[landmark].exists { return false }
            XCUIDevice.shared.rotateDigitalCrown(delta: 0.5)
        }
        return app.staticTexts[label].exists
    }

    /// Waits for several labels to be on screen *at the same moment*.
    ///
    /// One polled query rather than a wait per label, because the screen being checked here is
    /// the disarm confirmation and it clears itself after 600ms. Asking for one label and then
    /// the next would spend that window on the first question and could find the second gone
    /// through no fault of the app.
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
