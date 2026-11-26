import Foundation
import UserNotifications
import WatchKit
import SharedLogic

/// Arranging for a breach to happen when the app may not be running.
///
/// watchOS has no `AlarmManager`. The two mechanisms it does have are both partial, so both
/// are used:
///
/// 1. **A scheduled extended runtime session** relaunches the app at the deadline — but only
///    if the user has made Halotap the default responder for its session type. When they have
///    not, `startAtDate:` fails with `notApprovedToSchedule` and nothing happens.
/// 2. **A local notification** fires regardless, even with the app dead. It cannot run code,
///    so it cannot send an alert by itself; it buzzes the wrist and, if tapped, opens the app,
///    which then escalates on the way in. "Regardless" means regardless of the session: it
///    still needs notification permission, which Settings shows (`NotificationReach`).
///
/// Neither matches Wear OS, where an exact alarm wakes a receiver and a worker sends the
/// message whether or not anyone is looking. On Apple Watch a breach is only guaranteed to be
/// *noticed*, not *sent*, unless the app happens to be alive or the user is authorised for
/// scheduled sessions. That limitation is documented rather than papered over.
final class BreachScheduler: NSObject, WKExtendedRuntimeSessionDelegate {

    private var session: WKExtendedRuntimeSession?

    /// Called when a scheduled session actually relaunched us, so the caller can escalate.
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

    /// Asked for during setup, not at the deadline. A permission prompt appearing mid-breach
    /// would be both useless and dangerous.
    ///
    /// The answer used to be discarded, and nothing read it back later either, so refusing
    /// the prompt silently withdrew the one mechanism that works with the app dead. What the
    /// system decided is now returned, and Settings shows it.
    @discardableResult
    static func requestNotificationAuthorization() async -> NotificationReach {
        // The callback's Bool is ignored in favour of reading the settings back. It only says
        // yes or no, and "allowed, with alerts turned off" is a yes that does not reach the
        // wrist.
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

    // MARK: - Mechanisms

    private func scheduleSession(at deadline: Date) {
        let session = WKExtendedRuntimeSession()
        session.delegate = self
        // Fails with notApprovedToSchedule when the user has not made this the default
        // responder. That is reported through the delegate rather than thrown, and the
        // notification below is what covers it.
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

    // MARK: - WKExtendedRuntimeSessionDelegate

    func extendedRuntimeSessionDidStart(_ session: WKExtendedRuntimeSession) {
        // The app is awake because the deadline arrived. Buzz the wrist, then let the caller
        // send the alert.
        //
        // Which call does the buzzing matters. notifyUser(hapticType:) is ignored while the
        // app is in the foreground, and watchOS reads a scheduled session that played no
        // alarm as a misbehaving app: it offers the user a "disable this app's background
        // tasks" prompt, which would take the durability with it. So when the app is already
        // on screen -- the common case, since the deadline runs out while the user is
        // looking at the keypad -- play the haptic directly instead.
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
        self.session = nil
    }

    private static let notificationID = "halotap.breach"
}

/// Whether the deadline notification can reach the wrist, which is the whole of what a breach
/// is guaranteed to do on Apple Watch when the app is not running.
///
/// Built from two raw values rather than from `UNNotificationSettings`, which has no public
/// initialiser, so every case can be tested without a permission prompt no test can answer.
enum NotificationReach: Equatable {
    /// Allowed, with alerts. A deadline passing while the app is closed taps the wrist.
    case tapsWrist
    /// Allowed, but nothing will be presented: it goes to Notification Center and no further.
    case silent
    /// Refused. A deadline passing while the app is closed tells nobody, the user included.
    case refused
    /// Never answered, so it can still be asked for. A refusal cannot: watchOS shows the prompt
    /// once.
    case unanswered

    init(status: UNAuthorizationStatus, alerts: UNNotificationSetting) {
        switch status {
        case .notDetermined:
            self = .unanswered
        case .denied:
            self = .refused
        // Never requested here, but a quiet delivery is what the user would get if it were.
        case .provisional:
            self = .silent
        case .authorized, .ephemeral:
            // Only an explicit "disabled" counts against it. A platform that does not report
            // the alert setting at all says `notSupported`, and reading that as silent would put
            // a false warning on every watch that does not report it.
            self = alerts == .disabled ? .silent : .tapsWrist
        @unknown default:
            // The cautious reading. A warning that turns out to be false costs a look at the
            // settings; an all-clear that turns out to be false is the bug this type exists to
            // prevent.
            self = .silent
        }
    }
}
