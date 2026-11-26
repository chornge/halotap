import XCTest
import UserNotifications
@testable import Halotap

/// Reading the notification settings as what they mean for a breach with the app closed.
///
/// On the mapping rather than the live settings, because changing those needs a permission
/// prompt no test can answer. The cases that matter most are the ones that must *not* read as
/// fine: Settings shows the result, and a false all-clear there is the bug this replaced.
final class NotificationReachTests: XCTestCase {

    func testAllowedWithAlertsTapsTheWrist() {
        XCTAssertEqual(NotificationReach(status: .authorized, alerts: .enabled), .tapsWrist)
    }

    func testRefusedIsRefused() {
        XCTAssertEqual(NotificationReach(status: .denied, alerts: .disabled), .refused)
    }

    func testRefusedStaysRefusedWhateverTheAlertSettingSays() {
        // The alert setting describes how an allowed notification is shown. A refusal means it
        // is never delivered at all, so nothing in that field can rescue it.
        XCTAssertEqual(NotificationReach(status: .denied, alerts: .enabled), .refused)
    }

    func testNeverAskedCanStillBeAsked() {
        XCTAssertEqual(NotificationReach(status: .notDetermined, alerts: .notSupported), .unanswered)
    }

    func testAllowedWithAlertsTurnedOffIsSilent() {
        // A yes that does not reach the wrist. This is why the request reads the settings back
        // instead of trusting the Bool the prompt hands over.
        XCTAssertEqual(NotificationReach(status: .authorized, alerts: .disabled), .silent)
    }

    func testProvisionalIsSilent() {
        // Delivered quietly by definition, so it never taps anybody.
        XCTAssertEqual(NotificationReach(status: .provisional, alerts: .enabled), .silent)
    }

    func testAnUnreportedAlertSettingIsNotAWarning() {
        // A platform that does not report the alert setting says notSupported. Reading that as
        // silent would put a red line on every such watch, and a warning that is always there is
        // one that nobody reads.
        XCTAssertEqual(NotificationReach(status: .authorized, alerts: .notSupported), .tapsWrist)
    }
}
