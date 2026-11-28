import XCTest
import UserNotifications
@testable import Halotap

final class NotificationReachTests: XCTestCase {

    func testAllowedWithAlertsTapsTheWrist() {
        XCTAssertEqual(NotificationReach(status: .authorized, alerts: .enabled), .tapsWrist)
    }

    func testRefusedIsRefused() {
        XCTAssertEqual(NotificationReach(status: .denied, alerts: .disabled), .refused)
    }

    func testRefusedStaysRefusedWhateverTheAlertSettingSays() {
        XCTAssertEqual(NotificationReach(status: .denied, alerts: .enabled), .refused)
    }

    func testNeverAskedCanStillBeAsked() {
        XCTAssertEqual(NotificationReach(status: .notDetermined, alerts: .notSupported), .unanswered)
    }

    func testAllowedWithAlertsTurnedOffIsSilent() {
        XCTAssertEqual(NotificationReach(status: .authorized, alerts: .disabled), .silent)
    }

    func testProvisionalIsSilent() {
        XCTAssertEqual(NotificationReach(status: .provisional, alerts: .enabled), .silent)
    }

    func testAnUnreportedAlertSettingIsNotAWarning() {
        XCTAssertEqual(NotificationReach(status: .authorized, alerts: .notSupported), .tapsWrist)
    }
}
