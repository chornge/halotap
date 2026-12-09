import XCTest

/// What the standby screen draws, which the shared session tests cannot see.
final class StandbyUITests: HalotapUITestCase {

    func testLettingGoOpensTheChallenge() {
        // Full speed: this one never types and never reads the confirmation.
        launchFreshApp()
        completeSetup(duress: nil)

        armAndLetGo()

        expect("2 tries left")
        XCTAssertFalse(app.buttons["Settings"].exists, "settings was reachable mid-challenge")
    }

    func testTheCorrectPinDisarms() {
        launchFreshApp(slowMotion: true)
        completeSetup(duress: nil)
        armAndLetGo()
        expect("2 tries left")

        tapKeys(pin)

        expectTogether(["Disarmed", "Stay safe"])
        expect("HOLD")
    }

    /// Both journeys run the same assertions in the same order; only the typed code differs, and
    /// the difference is read afterwards from the alert record in settings.
    func testTheDuressCodeIsIndistinguishableFromARealDisarmAndAlertsAnyway() {
        launchFreshApp(slowMotion: true)
        completeSetup(duress: duress)

        armAndLetGo()
        expect("2 tries left")
        tapKeys(pin)
        expectTogether(["Disarmed", "Stay safe"])
        expect("HOLD")

        openSecurity(with: pin)
        XCTAssertTrue(
            app.staticTexts["No alerts yet"].waitForExistence(timeout: timeout),
            "an ordinary disarm recorded an alert"
        )

        relaunch()

        armAndLetGo()
        expect("2 tries left")
        tapKeys(duress)
        expectTogether(["Disarmed", "Stay safe"])
        expect("HOLD")

        openSecurity(with: pin)
        XCTAssertTrue(
            app.staticTexts[Self.alertOutcome].waitForExistence(timeout: timeout),
            "the duress code disarmed the watch and raised nothing"
        )
    }

    /// Whoever forced the duress code may make the wearer open Security with it too, and
    /// "Wrong PIN", the alert or the duress code would each give the duress away.
    func testTheDuressCodeOpensASecurityPageThatRevealsNothing() {
        launchFreshApp(slowMotion: true)
        completeSetup(duress: duress)
        armAndLetGo()
        expect("2 tries left")
        tapKeys(duress)
        expectTogether(["Disarmed", "Stay safe"])
        expect("HOLD")

        openSecurity(with: duress)

        expect("No alerts yet")
        XCTAssertFalse(app.staticTexts[Self.alertOutcome].exists, "the decoy showed the alert")
        scrollTo(app.staticTexts["Not set"])
        XCTAssertFalse(app.buttons["Remove duress code"].exists, "the decoy showed the duress code")
    }

    func testTheLastAlertIsNotOnTheFirstSettingsPage() {
        launchFreshApp(slowMotion: true)
        completeSetup(duress: duress)
        armAndLetGo()
        expect("2 tries left")
        tapKeys(duress)
        expect("HOLD")

        openSettings()

        XCTAssertFalse(
            canReach(Self.alertOutcome, knownToSitBelowIt: "Debug"),
            "the alert record is readable without the PIN"
        )
        XCTAssertFalse(app.staticTexts["Duress code"].exists, "the duress code is mentioned without the PIN")
    }

    func testRunningOutOfAttemptsRaisesTheAlertAndOffersAWayBack() {
        launchFreshApp(slowMotion: true)
        completeSetup(duress: nil)
        armAndLetGo()
        expect("2 tries left")

        tapKeys(wrongPin)
        expect("Last try")

        tapKeys(wrongPin)
        expect("Alert")

        app.buttons["I'm safe"].tap()
        expect("PIN to stand down")
        tapKeys(pin)

        expect("HOLD")
    }

    func testAPinChangedInSettingsDisarmsWithoutARelaunch() {
        launchFreshApp(slowMotion: true)
        completeSetup(duress: nil)

        openSecurity(with: pin)
        scrollTo(app.buttons["Change PIN"])
        app.buttons["Change PIN"].tap()
        expect("New PIN")
        tapKeys(newPin)
        expect("Enter it again")
        tapKeys(newPin)
        closeSheet(revealing: app.buttons["Security"])
        closeSettings()

        armAndLetGo()
        expect("2 tries left")
        tapKeys(newPin)
        expectTogether(["Disarmed", "Stay safe"])
    }

    /// The alert record's row, not the "Last alert" header, which one crown step can skip.
    /// Deterministic because these tests configure no contacts and no channel.
    private static let alertOutcome = "No alert channel set up"

    private let newPin = "1593"

    private func scrollTo(_ element: XCUIElement, maxSteps: Int = 40) {
        for _ in 0..<maxSteps where !element.exists {
            XCUIDevice.shared.rotateDigitalCrown(delta: 0.5)
        }
        XCTAssertTrue(element.exists, "never scrolled to \(element)")
    }

    private func openSecurity(with code: String, file: StaticString = #filePath, line: UInt = #line) {
        openSettings(file: file, line: line)
        scrollTo(app.buttons["Security"])
        app.buttons["Security"].tap()
        expect("Current PIN", file: file, line: line)
        tapKeys(code, file: file, line: line)
        expect("Last alert", file: file, line: line)
    }

    /// The top sheet's close button: the covered sheet's is still in the tree, first.
    private func closeSheet(revealing below: XCUIElement, file: StaticString = #filePath, line: UInt = #line) {
        let closes = app.buttons.matching(identifier: "close-sheet")
        XCTAssertTrue(
            closes.element(boundBy: 1).waitForExistence(timeout: timeout),
            "no way out of the sheet",
            file: file,
            line: line
        )
        closes.allElementsBoundByIndex.last?.tap()
        XCTAssertTrue(
            below.waitForExistence(timeout: timeout),
            "the sheet did not close",
            file: file,
            line: line
        )
    }

    private func closeSettings(file: StaticString = #filePath, line: UInt = #line) {
        // The sheet's system close button: one element that answers to the query several times.
        let close = app.buttons["Close"].firstMatch
        XCTAssertTrue(close.waitForExistence(timeout: timeout), "no way out of settings", file: file, line: line)
        close.tap()
        XCTAssertTrue(
            app.staticTexts["HOLD"].waitForExistence(timeout: timeout),
            "settings did not close",
            file: file,
            line: line
        )
    }

    private func openSettings(file: StaticString = #filePath, line: UInt = #line) {
        let gears = app.buttons.matching(identifier: "Settings")
        XCTAssertTrue(
            gears.firstMatch.waitForExistence(timeout: timeout),
            "no way into settings",
            file: file,
            line: line
        )
        // watchOS lists a toolbar button more than once, and only one copy is on screen.
        let gear = gears.allElementsBoundByIndex.first(where: \.isHittable) ?? gears.firstMatch
        gear.tap()
        // The first header, the only one guaranteed on screen when the sheet opens: where later
        // sections sit depends on the simulator's notification permission.
        XCTAssertTrue(
            app.staticTexts["Emergency contacts"].waitForExistence(timeout: timeout),
            "settings did not open",
            file: file,
            line: line
        )
    }
}
