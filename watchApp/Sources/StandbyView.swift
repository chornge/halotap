import CallKit
import Combine
import SwiftUI
import WatchKit
import SharedLogic

/// The call channel is always present; the user's HTTP channel is appended, never substituted,
/// so a misconfigured webhook cannot cost the call.
private func makeEscalator(
    callObserver: CXCallObserver,
    httpConfig: HttpEscalationConfig?,
    reason: BreachReason
) -> Escalator {
    var channels: [any EscalationChannel] = []
    if CallPolicy.shared.shouldCall(reason: reason, hasAlertChannel: httpConfig != nil) {
        channels.append(CallEscalationChannel(
            callObserver: callObserver,
            id: CallEscalationChannel.companion.ID
        ))
    }
    channels.append(HttpEscalationChannel(
        poster: DarwinHttpPoster(session: .shared),
        config: httpConfig,
        id: HttpEscalationChannel.companion.ID
    ))
    return Escalator(channels: channels, policy: .allChannels)
}

struct StandbyView: View {
    let secret: DisarmSecret
    let duressSecret: DisarmSecret?
    let contacts: [EmergencyContact]
    let store: SettingsStore
    let onSettingsChanged: () -> Void

    @State private var session: StandbySession
    @State private var state: any StandbyState
    @State private var entry = ""
    @State private var isHolding = false
    @Environment(\.scenePhase) private var scenePhase
    @Environment(\.isLuminanceReduced) private var isLuminanceReduced
    // Held across escalations: a fresh CXCallObserver may not yet know about a live call, and
    // that check is what stops the dial cutting off a call in progress.
    @State private var callObserver = CXCallObserver()
    @State private var markers: ArmedMarkerStore
    @State private var showingSettings = false
    @State private var scheduler = BreachScheduler()
    @State private var tokens = UserDefaultsBreachTokens(defaults: .standard)
    private let holdBreaks = HoldBreakLog(defaults: .standard)
    @State private var attemptSummary: String?
    // Whether the alert screen shows the stand-down keypad instead of its banner.
    @State private var clearingAlert = false
    /// Seconds before another stand-down code will be looked at. Zero when one will.
    @State private var standDownWait = 0
    /// Time left to resume a hold the system interrupted. Zero while the hold is unbroken.
    @State private var interruptedFor: Int64 = 0
    /// When the unbroken hold's lease was last handed over; zero when none is held.
    @State private var leaseRenewedAt: Int64 = 0
    /// When the wrist was last tapped to say the hold is armed; zero at the start of a hold.
    @State private var holdPulsedAt: Int64 = 0

    // Drives the challenge deadline, so that waiting in silence still escalates.
    private let heartbeat = Timer.publish(every: 0.25, on: .main, in: .common).autoconnect()

    /// Restores a hold interrupted by the app being torn down (e.g. by an incoming call). Done
    /// here, not in `.task`, so the screen never flashes HOLD on its way to ON WATCH.
    init(
        secret: DisarmSecret,
        duressSecret: DisarmSecret?,
        contacts: [EmergencyContact],
        store: SettingsStore,
        onSettingsChanged: @escaping () -> Void
    ) {
        self.secret = secret
        self.duressSecret = duressSecret
        self.contacts = contacts
        self.store = store
        self.onSettingsChanged = onSettingsChanged

        let markerStore = UserDefaultsArmedMarkerStore(defaults: .standard)
        let breachTokens = UserDefaultsBreachTokens(defaults: .standard)
        BootSession.clearIfRestarted(defaults: .standard, markers: markerStore, tokens: breachTokens)
        let newSession = Self.makeSession(secret: secret, duressSecret: duressSecret)

        var initial: any StandbyState = newSession.state
        if let saved = markerStore.load()?.int64Value {
            let now = AppClock.nowMillis()
            if StandbySession.companion.isArmedMarkerUsable(
                savedSinceMillis: saved,
                nowMillis: now,
                maxAgeMillis: StandbySession.companion.MAX_RESTORE_AGE_MILLIS
            ) {
                initial = newSession.restoreArmed(
                    heldSinceMillis: saved,
                    openDeadlineMillis: breachTokens.openToken(),
                    handledDeadlineMillis: breachTokens.handledToken(),
                    nowMillis: now
                )
            }
            if initial is StandbyStateArmed {
                HoldBreakLog(defaults: .standard).recordRestart(atMillis: AppClock.epochMillis())
            } else {
                // Rebooted, too old, or its deadline passed: drop it so it is not reconsidered.
                markerStore.save(sinceMillis: nil)
            }
        }

        _session = State(initialValue: newSession)
        _markers = State(initialValue: markerStore)
        _state = State(initialValue: initial)
    }

    private static func makeSession(secret: DisarmSecret, duressSecret: DisarmSecret?) -> StandbySession {
        // Kotlin default arguments do not cross into Swift: pass shared constants, not literals.
        StandbySession(
            secret: secret,
            maxAttempts: StandbySession.companion.DEFAULT_MAX_ATTEMPTS,
            graceMillis: UITestHooks.graceMillis,
            interruptedGraceMillis: StandbySession.companion.DEFAULT_INTERRUPTED_GRACE_MILLIS,
            duressSecret: duressSecret,
            // Persisted so force-quitting the app does not reset the stand-down delay.
            penalties: UserDefaultsStandDownPenaltyStore(defaults: .standard)
        )
    }

    var body: some View {
        NavigationStack { screen }
    }

    private var screen: some View {
        ZStack {
            Color.black.ignoresSafeArea()

            // Switched on appearance, not state: a duress breach must look exactly like a disarm.
            if let challenge = state as? StandbyStateChallenge {
                pinPad(challenge: challenge)
            } else if StandbyAppearanceKt.appearance(state) == .disarmed {
                banner(headline: "Disarmed", detail: "Stay safe", tint: .green)
                    // watchOS cannot close an app, so the confirmation returns to Idle instead.
                    // Disarmed is a Kotlin data object, so this id never changes: the task runs
                    // per disarm only because this branch is rebuilt each time.
                    // A duress breach clears the same way; its escalation must not be canceled.
                    .task(id: ObjectIdentifier(state as AnyObject)) {
                        try? await Task.sleep(
                            for: .seconds(UITestHooks.disarmConfirmationSeconds)
                        )
                        entry = ""
                        attemptSummary = nil
                        markers.save(sinceMillis: nil)
                        if StandbyAppearanceKt.shouldStandDown(state) {
                            tokens.clearOpen()
                            scheduler.standDown()
                        }
                        state = session.reset()
                    }
            } else if StandbyAppearanceKt.appearance(state) == .alert {
                // The alert has already gone out: this keypad only stands down, and is the only
                // way back to a usable watch.
                Group {
                    if clearingAlert {
                        PinKeypad(
                            entry: entry,
                            caption: standDownWait > 0 ? "Wait \(standDownWait)s" : "PIN to stand down",
                            captionTint: standDownWait > 0 ? .red : .gray,
                            onDigit: clearAlert,
                            onBackspace: { entry = String(entry.dropLast()) }
                        )
                        .task(id: clearingAlert) {
                            while clearingAlert && !Task.isCancelled {
                                let left = session.standDownDelayMillis(nowMillis: AppClock.nowMillis())
                                standDownWait = Int((Double(left) / 1000).rounded(.up))
                                try? await Task.sleep(for: .milliseconds(200))
                            }
                        }
                    } else {
                        banner(
                            headline: "Alert",
                            detail: attemptSummary ?? "Alerting contacts\u{2026}",
                            tint: .red,
                            actionLabel: "I'm safe",
                            onAction: { clearingAlert = true }
                        )
                    }
                }
            } else {
                holdPad(armed: state is StandbyStateArmed, interruptedFor: interruptedFor)
            }
        }
        // Not over the hold area, where a tap that misses it would arm. Only while idle: armed,
        // the whole screen is a hold target.
        .toolbar {
            if state is StandbyStateIdle {
                ToolbarItem(placement: .topBarTrailing) {
                    Button("Settings", systemImage: "gearshape.fill") { showingSettings = true }
                }
            }
        }
        // The only place a breach is escalated from. Not inside a branch above, because a duress
        // breach is drawn as "Disarmed" and must still escalate.
        .task(id: breachIdentity) {
            guard let breached = state as? StandbyStateBreached else { return }
            // Unstructured: the duress screen clears itself quickly, and a child task would be
            // canceled with it mid-dial. `escalate` dedupes on the breach token.
            Task { await escalate(breached) }
        }
        .task {
            scheduler.onSessionStarted = { escalateMissedBreach() }
            escalateMissedBreach()
            // A hold restored from before a teardown: its deadline must be live again.
            handOverDeadline()
        }
        .sheet(isPresented: $showingSettings) {
            SettingsView(store: store, onChanged: onSettingsChanged)
        }
        // @State keeps the session built by the first init, so a code changed in Settings would
        // go unused until a relaunch. Settings only opens while idle, so nothing is lost.
        .onChange(of: [secret.encoded, duressSecret?.encoded]) {
            session = Self.makeSession(secret: secret, duressSecret: duressSecret)
            state = session.state
        }
        .onReceive(heartbeat) { _ in
            let now = AppClock.nowMillis()
            if session.deadlineMillis() != nil {
                state = session.tick(nowMillis: now)
            }
            interruptedFor = session.interruptedRemainingMillis(nowMillis: now)
            renewHoldLease(now: now)
            pulseWhileHolding(now: now)
        }
        // The backstop for a teardown, such as an incoming call, that ends the gesture late.
        .onChange(of: scenePhase, initial: true) { _, phase in
            if phase == .active { holdBreaks.markBack(atMillis: AppClock.epochMillis()) }
            guard phase != .active, isHolding else { return }
            isHolding = false
            breakHold(phase: phase, nowMillis: AppClock.nowMillis())
            handOverDeadline()
        }
        .onChange(of: isLuminanceReduced) { _, dimmed in
            if dimmed { holdBreaks.markDimmed() }
        }
    }

    /// Nil unless breached, so the escalation task runs once per breach and otherwise idles.
    private var breachIdentity: ObjectIdentifier? {
        (state as? StandbyStateBreached).map { ObjectIdentifier($0) }
    }

    private func holdPad(armed: Bool, interruptedFor: Int64) -> some View {
        VStack(spacing: 6) {
            Text(armed ? "ON WATCH" : "HOLD")
                .font(.system(size: 22, weight: .bold))
                .foregroundColor(armed ? .orange : .gray)
            Group {
                if armed && interruptedFor > 0 {
                    // Dimmed, watchOS redraws about once a minute, so a countdown would sit frozen.
                    Text("Hold to resume\n" + (isLuminanceReduced
                        ? "Alert at \(alertTime)"
                        : "Alert in \(Self.minutes(interruptedFor))"))
                        .foregroundColor(.red)
                } else {
                    Text(armed ? "Release when safe" : "Press and hold to arm")
                        .foregroundColor(.gray)
                }
            }
            .font(.system(size: 12))
            .multilineTextAlignment(.center)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .contentShape(Rectangle())
        // A zero-distance drag reports press and release separately; LongPressGesture does not.
        .gesture(
            DragGesture(minimumDistance: 0)
                .onChanged { _ in
                    guard !isHolding else { return }
                    isHolding = true
                    holdPulsedAt = 0
                    let resuming = state is StandbyStateArmed && session.deadlineMillis() != nil
                    state = session.hold(nowMillis: AppClock.nowMillis())
                    if let armed = state as? StandbyStateArmed {
                        if resuming {
                            tokens.clearOpen()
                            scheduler.standDown()
                        }
                        markers.save(sinceMillis: KotlinLong(value: armed.heldSinceMillis))
                    }
                }
                .onEnded { _ in
                    // Already handled if the scene went inactive first.
                    guard isHolding else { return }
                    isHolding = false
                    // SwiftUI has no gesture-canceled callback. An inactive scene means the system
                    // took the screen (e.g. an incoming call) and the user has not let go.
                    let now = AppClock.nowMillis()
                    if scenePhase == .active {
                        state = session.release(nowMillis: now)
                    } else {
                        breakHold(phase: scenePhase, nowMillis: now)
                    }
                    handOverDeadline()
                    // A leftover marker would re-arm the app on its next launch.
                    if !(state is StandbyStateArmed) { markers.save(sinceMillis: nil) }
                }
        )
    }

    private func pinPad(challenge: StandbyStateChallenge) -> some View {
        PinKeypad(
            entry: entry,
            caption: challenge.attemptsRemaining > 1
                ? "\(challenge.attemptsRemaining) tries left"
                : "Last try",
            captionTint: challenge.attemptsRemaining > 1 ? .gray : .red,
            // From the session, not the deadline: it owns the clamping and the refreshed window.
            remainingFraction: { session.remainingFraction(nowMillis: AppClock.nowMillis()) },
            onDigit: append,
            onBackspace: { entry = String(entry.dropLast()) }
        )
    }

    private func banner(
        headline: String,
        detail: String,
        tint: Color,
        actionLabel: String? = nil,
        onAction: (() -> Void)? = nil
    ) -> some View {
        VStack(spacing: 6) {
            Text(headline)
                .font(.system(size: 22, weight: .bold))
                .foregroundColor(tint)
            Text(detail)
                .font(.system(size: 12))
                .foregroundColor(.gray)
                .multilineTextAlignment(.center)
            if let actionLabel, let onAction {
                Button(actionLabel, action: onAction)
                    .font(.system(size: 12))
                    .padding(.top, 4)
            }
        }
    }

    /// Escalates a challenge whose deadline passed while the app was not running, but only if it
    /// passed recently; a stale one only notifies.
    private func escalateMissedBreach() {
        let action = MissedBreach.shared.actionFor(
            openDeadlineMillis: tokens.openToken(),
            handledDeadlineMillis: tokens.handledToken(),
            nowMillis: AppClock.nowMillis(),
            maxLateMillis: MissedBreach.shared.MAX_LATE_ESCALATION_MILLIS
        )

        guard action == .escalate else {
            if action == .notifyOnly { attemptSummary = "A breach was missed while closed" }
            return
        }

        // Only sets the state: the container's task escalates it. Escalating here too would
        // run two escalations for one breach.
        state = StandbyStateBreached(reason: .deadlinePassed)
    }

    /// Raises the alarm for one breach at most once, keyed on its challenge-deadline token,
    /// since one breach can be reported by several triggers.
    private func escalate(_ breached: StandbyStateBreached) async {
        let token = tokens.openToken()
        guard !EscalationVerdicts.shared.isAlreadyHandled(
            token: token,
            handledToken: tokens.handledToken()
        ) else { return }
        // Recorded before the first suspension point, so a second trigger mid-dial is turned away.
        tokens.markHandled(token: token)

        // One reading for both the outgoing alert and the stored record.
        let occurredAt = AppClock.epochMillis()
        // Read now, not when the screen appeared, so a just-edited message or channel is used.
        let configured = store.load()
        let context = BreachContext(
            reason: breached.reason,
            occurredAtMillis: occurredAt,
            contacts: contacts,
            message: BreachMessages.shared.forBreach(
                reason: breached.reason,
                custom: configured.alertMessage
            ),
            settingsUnreadable: configured.unreadable
        )
        markers.save(sinceMillis: nil)
        scheduler.standDown()

        let escalator = makeEscalator(
            callObserver: callObserver,
            httpConfig: configured.http,
            reason: breached.reason
        )
        // Retried in-process only: watchOS gives a suspended app no way to wake itself, so a
        // retry waits for the app to run again.
        var progress = EscalationProgress()
        var run: Int32 = 0
        while true {
            let summary: String
            var retrying = false
            do {
                let attempts = try await escalator.escalate(context: context, progress: progress)
                summary = summarize(attempts)
                retrying = EscalationVerdicts.shared.verdictFor(
                    attempts: attempts,
                    runAttemptCount: run,
                    maxRetries: EscalationVerdicts.shared.DEFAULT_MAX_RETRIES
                ) == .retry
                progress = progress.after(attempts: attempts)
            } catch {
                summary = "Could not reach contacts"
            }
            // A later breach owns the screen and the record; this one keeps retrying regardless.
            if tokens.handledToken() == token {
                attemptSummary = retrying ? "\(summary). Trying again\u{2026}" : summary
                // Written after every run, whatever the outcome, and standing down must not erase it.
                store.saveLastAlert(record: AlertRecord(
                    occurredAtMillis: occurredAt,
                    reason: breached.reason,
                    detail: summary
                ))
            }
            guard retrying else { return }
            try? await Task.sleep(
                for: .milliseconds(EscalationVerdicts.shared.retryDelayMillis(runAttemptCount: run))
            )
            run += 1
        }
    }

    private func summarize(_ attempts: [EscalationAttempt]) -> String {
        if attempts.contains(where: { $0.outcome is EscalationOutcomePartial }) {
            return "Some contacts not reached"
        }
        let sent = attempts.filter { $0.outcome is EscalationOutcomeSent }
        if !sent.isEmpty {
            return "Alert sent via " + sent.map(\.channelId).joined(separator: ", ")
        }
        // Below Sent: openSystemURL reports nothing back, so a call is never claimed reached.
        if attempts.contains(where: { $0.outcome is EscalationOutcomeUnconfirmed }) {
            return "Alert handed off, not confirmed"
        }
        if attempts.allSatisfy({ $0.outcome is EscalationOutcomeNotConfigured }) {
            return "No alert channel set up"
        }
        return "Could not reach contacts"
    }

    private func append(_ digit: Character) {
        entry.append(digit)
        guard entry.count >= pinLength else { return }
        state = session.submit(entry: entry, nowMillis: AppClock.nowMillis())
        entry = ""
        if state is StandbyStateChallenge { pulseTwice() }
        // A wrong PIN restarts the deadline; the system must not breach at the old one.
        handOverDeadline()
    }

    private func pulseWhileHolding(now: Int64) {
        guard isHolding, state is StandbyStateArmed,
              now - holdPulsedAt >= StandbySession.companion.HOLD_PULSE_MILLIS else { return }
        holdPulsedAt = now
        WKInterfaceDevice.current().play(.start)
    }

    /// watchOS dims the screen a minute or two into a still hold, and no API keeps it lit. Without
    /// the buzz, the only sign is a pulse that stops.
    private func breakHold(phase: ScenePhase, nowMillis: Int64) {
        holdBreaks.record(
            HoldBreak.cause(phase: phase, dimmed: isLuminanceReduced),
            atMillis: AppClock.epochMillis()
        )
        state = session.interrupt(nowMillis: nowMillis)
        WKInterfaceDevice.current().play(.retry)
    }

    private func pulseTwice() {
        WKInterfaceDevice.current().play(.failure)
        Task {
            try? await Task.sleep(for: .milliseconds(400))
            WKInterfaceDevice.current().play(.failure)
        }
    }

    /// Hands the pending deadline to the system, so the breach fires if this app does not. Called
    /// where the state changes rather than from an observer: the app may be on its way out.
    private func handOverDeadline() {
        guard let deadline = session.deadlineMillis()?.int64Value else { return }
        tokens.open(token: deadline)
        scheduler.challengeOpened(
            deadline: Date().addingTimeInterval(Double(deadline - AppClock.nowMillis()) / 1000)
        )
    }

    /// An unbroken hold has no deadline, so the system gets a lease instead: if the app stops
    /// without warning, such as a crash, the breach comes when the lease runs out.
    private func renewHoldLease(now: Int64) {
        guard let lease = session.holdLeaseMillis(nowMillis: now)?.int64Value else {
            leaseRenewedAt = 0
            return
        }
        guard leaseRenewedAt == 0
            || now - leaseRenewedAt >= StandbySession.companion.HOLD_LEASE_RENEW_MILLIS else { return }
        leaseRenewedAt = now
        tokens.open(token: lease)
        scheduler.challengeOpened(deadline: Date().addingTimeInterval(Double(lease - now) / 1000))
    }

    private var alertTime: String {
        let left = session.interruptedRemainingMillis(nowMillis: AppClock.nowMillis())
        return Date()
            .addingTimeInterval(Double(left) / 1000)
            .formatted(date: .omitted, time: .shortened)
    }

    private static func minutes(_ millis: Int64) -> String {
        let seconds = (millis + 999) / 1000
        let rest = String(seconds % 60)
        return "\(seconds / 60):" + String(repeating: "0", count: 2 - rest.count) + rest
    }

    /// The alert screen's keypad. A wrong code leaves the alert standing.
    private func clearAlert(_ digit: Character) {
        // Swallowed, not queued, so a code typed during the wait cannot spend the next attempt.
        guard standDownWait == 0 else { return }

        entry.append(digit)
        guard entry.count >= pinLength else { return }
        state = session.clearBreach(entry: entry, nowMillis: AppClock.nowMillis())
        entry = ""
        guard !(state is StandbyStateBreached) else {
            pulseTwice()
            return
        }
        clearingAlert = false
        attemptSummary = nil
        tokens.clearOpen()
        markers.save(sinceMillis: nil)
    }
}
