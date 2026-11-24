import XCTest

/// First run on the watch.
///
/// The headline here is the first test. The Apple Watch build once shipped a compiled-in
/// `1234`, which is the kind of placeholder that reaches a release precisely because nothing
/// looks wrong when it does: the app opens, it arms, it disarms. The only way to see it is to
/// launch an app that has never been set up and check what it asks for.
final class SetupUITests: HalotapUITestCase {

    func testAFreshInstallAsksForAPinRatherThanArming() {
        launchFreshApp()
        expect("Choose a PIN")

        // Not merely "a PIN screen is also shown". There must be no way to arm a watch that
        // has no disarm code, because nothing could then disarm it.
        XCTAssertFalse(app.staticTexts["HOLD"].exists, "a watch with no PIN offered to arm")
        XCTAssertFalse(app.staticTexts["ON WATCH"].exists)
    }

    func testAPinIsNotAcceptedUntilItHasBeenTypedTwice() {
        launchFreshApp()
        expect("Choose a PIN")
        tapKeys(pin)

        expect("Enter it again")
        tapKeys(wrongPin)

        // A PIN mistyped here is a PIN the user cannot enter under pressure later, and the
        // only way out of that would be deleting the app.
        expect("Did not match. Start again")
        XCTAssertFalse(app.staticTexts["HOLD"].exists, "a mismatched PIN was accepted")
    }

    func testADuressCodeIdenticalToThePinIsRefused() {
        launchFreshApp()
        expect("Choose a PIN")
        tapKeys(pin)
        expect("Enter it again")
        tapKeys(pin)

        expect("Duress code?")
        app.buttons["Set"].tap()
        expect("Choose a duress code")
        tapKeys(pin)

        // Accepting it would be the worst of both: the user believes they have a silent
        // alarm, and the code that disarms is the code that raises it.
        expect("Must differ from your PIN")
    }

    func testFinishingSetupLandsOnTheHoldScreen() {
        launchFreshApp()
        completeSetup(duress: nil)

        expect("Press and hold to arm")
        XCTAssertTrue(app.buttons["Settings"].exists, "no way into settings from the idle screen")
    }
}
