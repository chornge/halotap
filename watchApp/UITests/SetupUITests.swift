import XCTest

final class SetupUITests: HalotapUITestCase {

    func testAFreshInstallAsksForAPinRatherThanArming() {
        launchFreshApp()
        expect("Choose a PIN")

        XCTAssertFalse(app.staticTexts["HOLD"].exists, "a watch with no PIN offered to arm")
        XCTAssertFalse(app.staticTexts["ON WATCH"].exists)
    }

    func testAPinIsNotAcceptedUntilItHasBeenTypedTwice() {
        launchFreshApp()
        expect("Choose a PIN")
        tapKeys(pin)

        expect("Enter it again")
        tapKeys(wrongPin)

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

        expect("Must differ from your PIN")
    }

    func testFinishingSetupLandsOnTheHoldScreen() {
        launchFreshApp()
        completeSetup(duress: nil)

        expect("Press and hold to arm")
        XCTAssertTrue(app.buttons["Settings"].exists, "no way into settings from the idle screen")
    }
}
