import Foundation
import UserNotifications
import WatchKit
import SharedLogic

/// Arranges for a breach to happen when the app may not be running, using both of watchOS's
/// partial mechanisms:
///
/// 1. A scheduled extended runtime session relaunches the app at the deadline, but only if the
///    user has made Halotap the default responder for its session type.
/// 2. A local notification fires even with the app dead, given notification permission. It
///    cannot run code; tapping it opens the app, which escalates on the way in.
///
/// So a breach is guaranteed to be noticed, not sent, unless the app is alive or (1) applies.
final class BreachScheduler: NSObject, WKExtendedRuntimeSessionDelegate {

    private var session: WKExtendedRuntimeSession?

    /// Called when a scheduled session has relaunched the app, so the caller can escalate.
    var onSessionStarted: (() -> Void)?

    func challengeOpened(deadline: Date) {
        scheduleSession(at: deadline)
        scheduleNotification(at: deadline)
    }

    func standDown() {
        session?.invalidate()
        session = nil
        UNUserNotificationCenter.current()
            .removePendingNotificationRequests(withIdentifiers: [Self.notificationID])
    }

    /// Asked for during setup, never at the deadline: a prompt mid-breach would be dangerous.
    @discardableResult
    static func requestNotificationAuthorization() async -> NotificationReach {
        // The callback's Bool is ignored: "allowed, with alerts turned off" is a yes that does
        // not reach the wrist.
        _ = try? await UNUserNotificationCenter.current()
            .requestAuthorization(options: [.alert, .sound])
        return await notificationReach()
    }

    /// What the deadline notification would do if it fired now. Never prompts.
    static func notificationReach() async -> NotificationReach {
        let settings = await UNUserNotificationCenter.current().notificationSettings()
        return NotificationReach(
            status: settings.authorizationStatus,
            alerts: settings.alertSetting
        )
    }

    /// Whether the system will relaunch the app at a scheduled time.
    static func scheduledSessionsAvailable() async -> Bool {
        await withCheckedContinuation { continuation in
            WKExtendedRuntimeSession.requestAutoLaunchAuthorizationStatus { status, _ in
                continuation.resume(returning: status == .active)
            }
        }
    }

    private func scheduleSession(at deadline: Date) {
        // A deadline that moved, after a wrong PIN, must not relaunch the app at its old time.
        self.session?.invalidate()
        let session = WKExtendedRuntimeSession()
        session.delegate = self
        // Without default-responder approval this fails via the delegate, not by throwing;
        // the notification covers that case.
        session.start(at: deadline)
        self.session = session
    }

    private func scheduleNotification(at deadline: Date) {
        let content = UNMutableNotificationContent()
        content.title = "Halotap"
        content.body = "You did not disarm. Open Halotap to send the alert."
        content.sound = .default

        let after = max(deadline.timeIntervalSinceNow, 1)
        let request = UNNotificationRequest(
            identifier: Self.notificationID,
            content: content,
            trigger: UNTimeIntervalNotificationTrigger(timeInterval: after, repeats: false)
        )

        let center = UNUserNotificationCenter.current()
        center.removePendingNotificationRequests(withIdentifiers: [Self.notificationID])
        center.add(request)
    }

    func extendedRuntimeSessionDidStart(_ session: WKExtendedRuntimeSession) {
        // notifyUser(hapticType:) is ignored in the foreground, and a scheduled session that
        // plays no alarm can make watchOS offer to disable the app's background tasks.
        if WKApplication.shared().applicationState == .active {
            WKInterfaceDevice.current().play(.notification)
        } else {
            session.notifyUser(hapticType: .notification)
        }
        onSessionStarted?()
    }

    func extendedRuntimeSessionWillExpire(_ session: WKExtendedRuntimeSession) {}

    func extendedRuntimeSession(
        _ session: WKExtendedRuntimeSession,
        didInvalidateWith reason: WKExtendedRuntimeSessionInvalidationReason,
        error: Error?
    ) {
        // A replaced session reports in after its successor is already scheduled.
        if self.session === session { self.session = nil }
    }

    private static let notificationID = "halotap.breach"
}

/// Whether the deadline notification can reach the wrist. Built from raw values because
/// `UNNotificationSettings` has no public initializer, so every case is testable without a prompt.
enum NotificationReach: Equatable {
    case tapsWrist
    /// Allowed, but delivered only to Notification Center.
    case silent
    /// A deadline passing while the app is closed tells nobody.
    case refused
    /// Can still be requested; watchOS shows the prompt only once.
    case unanswered

    init(status: UNAuthorizationStatus, alerts: UNNotificationSetting) {
        switch status {
        case .notDetermined:
            self = .unanswered
        case .denied:
            self = .refused
        // Never requested, but provisional delivery is quiet.
        case .provisional:
            self = .silent
        case .authorized, .ephemeral:
            // Only an explicit "disabled" counts: `notSupported` must not read as silent.
            self = alerts == .disabled ? .silent : .tapsWrist
        @unknown default:
            // Cautious: a false warning is cheaper than a false all-clear.
            self = .silent
        }
    }
}
