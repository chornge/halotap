import XCTest

/// The screen the app actually is, driven the way a user drives it.
///
/// `StandbySession` is covered by the shared tests and that is where the rules about attempts
/// and deadlines belong. What they cannot see is what gets *drawn*, and on this platform that
/// is exactly what broke: the duress branch escalated from inside the red alert view, and a
/// duress breach is drawn as an ordinary disarm, so the alert view never appeared and nothing
/// was ever sent. Every rule was right. The screen was wrong.
final class StandbyUITests: HalotapUITestCase {

    func testLettingGoOpensTheChallenge() {
        // Full speed: this one never types and never reads the confirmation.
        launchFreshApp()
        completeSetup(duress: nil)

        armAndLetGo()

        expect("2 tries left")
        // Nobody should be able to wander into settings during a challenge that is already
        // being timed.
        XCTAssertFalse(app.buttons["Settings"].exists, "settings was reachable mid-challenge")
    }

    func testTheCorrectPinDisarms() {
        launchFreshApp(slowMotion: true)
        completeSetup(duress: nil)
        armAndLetGo()
        expect("2 tries left")

        tapKeys(pin)

        expectTogether(["Disarmed", "Stay safe"])
        // Not a dead end. watchOS cannot close itself, so the app returns to idle rather than
        // stranding the user on a screen the Digital Crown can only suspend.
        expect("HOLD")
    }

    /// The invariant the duress code rests on: it has to look exactly like disarming, and it
    /// has to alert anyway.
    ///
    /// Both halves are asserted, because each is useless alone. The two journeys below run the
    /// same assertions in the same order; the only difference is which code is typed. What
    /// separates them is invisible on the screen by design and is read afterwards, from the
    /// alert record in settings.
    ///
    /// The Wear suite compares the two rendered trees outright, which is stronger. It can only
    /// do that because a Compose test can freeze the clock: here the confirmation clears itself
    /// after 600ms of real time and nothing outside the app can stop it.
    func testTheDuressCodeIsIndistinguishableFromARealDisarmAndAlertsAnyway() {
        launchFreshApp(slowMotion: true)
        completeSetup(duress: duress)

        armAndLetGo()
        expect("2 tries left")
        tapKeys(pin)
        expectTogether(["Disarmed", "Stay safe"])
        expect("HOLD")

        openSettings()
        XCTAssertFalse(
            canReach(Self.alertOutcome, knownToSitBelowIt: "Duress code"),
            "an ordinary disarm recorded an alert"
        )

        relaunch()

        armAndLetGo()
        expect("2 tries left")
        tapKeys(duress)
        // Identical to the real disarm above, which is the whole point of the code.
        expectTogether(["Disarmed", "Stay safe"])
        expect("HOLD")

        openSettings()
        // And the half nobody is meant to see. A convincing disarm that sends nothing is the
        // failure this test exists for, and it is the one that shipped.
        XCTAssertTrue(
            canReach(Self.alertOutcome, knownToSitBelowIt: "Duress code"),
            "the duress code disarmed the watch and raised nothing"
        )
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

        // The alert has already gone out, so this is not a second chance at the challenge. It
        // is the way back to a usable watch, which the app would otherwise not have.
        app.buttons["I'm safe"].tap()
        expect("PIN to stand down")
        tapKeys(pin)

        expect("HOLD")
    }

    /// The alert record's own row, which is the evidence that an alarm was raised.
    ///
    /// Not the "Last alert" section header above it, which is what this looked for first and
    /// is the wrong thing twice over. A header is about 18pt against a row's 47pt, so a single
    /// crown step can pass clean over it while the rows below stay on screen: it was found by
    /// luck of alignment until a section was added above and the luck changed. And the header
    /// is only a label. This is the outcome the watch actually recorded, which is the thing
    /// worth asserting.
    ///
    /// Deterministic here because the test configures no contacts and no endpoint, so every
    /// channel reports NotConfigured and `summarize` says so.
    private static let alertOutcome = "No alert channel set up"

    private func openSettings(file: StaticString = #filePath, line: UInt = #line) {
        let gear = app.buttons["Settings"]
        XCTAssertTrue(
            gear.waitForExistence(timeout: timeout),
            "no way into settings",
            file: file,
            line: line
        )
        gear.tap()
        // The first header, because it is the only one guaranteed to be on screen when the
        // sheet opens. This looked for "Disarm PIN" until the notification section above it
        // pushed it below the fold, and how far depends on the simulator's notification
        // permission, which is a property of the machine rather than of the app.
        XCTAssertTrue(
            app.staticTexts["Emergency contacts"].waitForExistence(timeout: timeout),
            "settings did not open",
            file: file,
            line: line
        )
    }
}
