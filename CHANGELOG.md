# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

The version is declared once, as `appVersion` in `gradle/libs.versions.toml`. Releasing means
bumping it, adding a section here, and pushing a matching `v`-prefixed tag; the release workflow
refuses a tag that disagrees with the catalog.

## [Unreleased]

## [0.4.11] - 2027-01-02

The Wear OS watch shows contacts, the alert message and the alert channel from the phone as soon
as they arrive, instead of after Halotap restarts. The iPhone app says what an Apple Watch breach
can do with and without an alert channel. Halotap uses kmpeer 1.0.0.

### Changed

- **kmpeer 1.0.0.** The first stable release has the same API as 0.1.3, so Halotap's code does
  not change. Both syncs it carries were exercised on a paired iPhone and Apple Watch and on a
  paired Android phone and Wear OS watch before the release.

- **The iPhone app says what a breach can do.** Without a channel, an Apple Watch breach can only
  call one contact, and watchOS asks the wearer to tap Call first. With one, the alert also goes
  to the webhook, or Twilio texts every contact. The last footer no longer says the contacts never
  leave the watch, since a breach sends them to the alert channel; it says the iPhone app never
  receives them.

### Fixed

- **The Wear OS watch shows settings from the phone as they arrive.** Contacts, the alert message
  and the alert channel set on the phone were saved on the watch, but its screens kept showing the
  old ones until Halotap was started again, and swiping it away does not do that. The watch now
  redraws whenever its stored settings change.

## [0.4.10] - 2026-12-09

Apple Watch buzzes once when watchOS dims the screen and breaks a hold, so the wearer knows to
hold again. Every app shows its version at the end of its settings.

### Added

- **The version in Settings.** Apple Watch and Wear OS Settings, the iPhone channel screen and
  the Android phone's setup screen end with a "Version" line, so the build a device runs is
  known without opening TestFlight or the Play Store

### Changed

- **Apple Watch buzzes when a hold breaks.** watchOS dims the screen a minute or two into a
  hold, even with the wrist raised, because a finger held still is not a new touch, and it
  gives apps no way to keep the screen lit. A dimmed app is not active, so the hold becomes an
  interruption. Until now the only sign was a pulse that stopped; the watch now buzzes once,
  so the wearer can hold again right away

## [0.4.9] - 2026-12-09

Apple Watch Settings shows the last hold that watchOS broke: when it broke, what watchOS
reported, and how long Halotap took to be active again. A dimmed "Hold to resume" screen shows
the clock time the alert goes out, instead of a countdown that sat frozen until the wrist was
raised.

### Added

- **Apple Watch Settings shows the last broken hold.** When watchOS takes the screen during a
  hold, Halotap records when, what watchOS reported (the screen dimmed, Halotap was sent to the
  background, Halotap was paused with the screen lit, or Halotap restarted) and how long it took
  to be active again. On a Series 12, holds broke about two minutes in with no call or
  notification to blame, and the iPhone's log could not show why

### Changed

- **A dimmed "Hold to resume" screen shows the alert time.** watchOS redraws a dimmed app only
  about once a minute, so the countdown sat frozen until the wrist was raised. Dimmed, the
  screen now shows the clock time the alert goes out, which stays right without redrawing

## [0.4.8] - 2026-12-08

Both watches tap the wrist every two seconds while a hold is armed, and twice for a wrong PIN, so
a wearer can tell without looking that a touch armed the watch. On Apple Watch, Settings moved
out of the hold area into the toolbar, where a tap that misses it no longer arms the watch. The
PIN keypad fills the screen, and choosing a PIN or duress code shows the digits.

### Added

- **Both watches tap the wrist while a hold is armed, and twice for a wrong PIN.** While the
  finger is down, a tap every two seconds says without looking that the touch armed the watch,
  so a wearer who meant to open Settings finds out before walking away. The taps stop when the
  finger lifts. A wrong PIN, in the challenge or when standing down an alert, taps twice. The
  right PIN and the duress code do not tap, so the duress code still looks like a disarm. The
  interval is `StandbySession.HOLD_PULSE_MILLIS`, shared by both apps

### Changed

- **Settings opens from the toolbar, outside the hold area.** The gear was a 12-point icon
  drawn over the hold area, which arms on any touch, so a tap that missed it armed the watch. It
  is now a toolbar button beside the clock, shown only while idle
- **The PIN keypad fills the screen.** Its keys were a fixed 32 by 28 points on every watch.
  They now share the space below the entry, about 58 by 30 points on a 42 mm watch, and the
  backspace key stays clear of the display's rounded corner
- **Choosing a PIN or duress code shows the digits.** First-run setup and the Security editor
  show what was typed, so a wrong digit can be caught before confirming. Disarming and standing
  down an alert still show dots

## [0.4.7] - 2026-12-04

On Wear OS, a disarm that races the alarm now recalls a breach the watch already handed to the
phone, so the phone does not text it, even if the phone was out of reach when the watch was
disarmed. `make wear-pair-check` matches what the phone logs for a sent relay, and now also checks
a recall. `make test-phone` runs a failed iPhone UI test once more before failing the build.

### Fixed

- **A disarm that races the alarm recalls a breach already handed to the phone.** A Wear OS
  watch that cannot text hands each breach to the phone, and canceling the escalation stopped
  nothing once it had: the phone texted every contact, or, if it was out of reach, texted them
  once it was back in reach. The watch now sends a recall in the breach's place, and the phone
  does not text a breach it receives recalled. No recall is sent while an earlier breach is still
  waiting on the phone, because the recall would replace it. The watch's last alert then reads
  "Canceled before your phone texted"
- **`make wear-pair-check` passes a relay the phone reports as sent.** It still looked for
  "delivered", which the phone stopped logging in 0.4.6, so a working relay failed the check.
  It now also checks that a breach recalled while the phone is out of reach is never texted
- **`make test-phone` runs a failed iPhone UI test once more before failing.** On CI runners the
  simulator sometimes drops typed characters or stops answering accessibility queries
  (`kAXErrorIPCTimeout`), which fails a test that passes when run again. The second run starts in
  a new test runner process, and every test launches the app from a reset state, so it starts
  clean. A test that fails twice still fails the build, and the first failure stays in the log

## [0.4.6] - 2026-12-03

Settings saved on the Wear OS watch or the Android phone are written in one step before the save
returns, and the watch says "Alert sent" rather than "Contacts alerted". A disarm that races the
alarm stops the texts and webhook calls not yet made, and a retry that hands texts to the radio
without a confirmation is no longer reported as sent. On Wear OS, the phone reports a relayed
breach's result again if the first report was lost. On Apple Watch, a restart ends a hold and any
open challenge, and a PIN or duress code the Keychain refuses is reported instead of lost.
`:sharedLogic` now depends on kotlinx-coroutines, and Halotap uses kmpeer 0.1.3.

### Fixed

- **Settings are on disk as soon as they are saved, and saved whole.** On the Wear OS watch and
  the Android phone, each part of a save was queued to be written later, so the app being
  killed straight after could lose the change, or keep a contact count without the contacts.
  Each save is now a single write that finishes before the save returns
- **An alert is reported as sent, not as reaching contacts.** The watch said "Contacts alerted"
  once the network accepted a text, Twilio queued it or a webhook answered 2xx, and none of
  those shows that a contact received it. It now says "Alert sent". An alert handed off with no
  answer at all, such as the Apple Watch's call, says "Alert handed off, not confirmed" rather
  than "Alert sent, delivery unconfirmed"
- **On Apple Watch, a restart ends a hold, as it does on Wear OS.** The app told a hold from
  before a restart apart only by its clock reading, and that clock restarts at zero. So a hold
  armed early in the previous boot could come back as ON WATCH when the app was opened after
  the restart, and a challenge left open could raise an alert for a walk that ended with it.
  The first launch after a restart now clears both, recognizing the restart by the boot
  identifier watchOS gives each boot
- **A disarm that races the alarm stops the texts and webhook calls not yet made.** On Wear OS,
  disarming in time cancels an escalation the alarm had already started, but the texts and
  HTTP requests it had queued ran to the end anyway. Canceling now stops every text not yet
  handed to the radio and closes an HTTP request in flight. Each send also started a thread
  that was never shut down; sends now share one pool
- **The watch learns what the phone texted even if the first report was lost.** When the Wear
  OS watch hands a breach to the phone, the phone texts the contacts and reports back. If that
  report did not reach the watch, a second delivery of the same breach was skipped, so the
  watch kept showing "Handed to your phone to text" although the texts had gone out. The phone
  now keeps each breach's result and reports it again on a repeat delivery, without texting
  anyone twice. It also stores the result with a write that finishes before it reports
- **A retry whose remaining texts are unconfirmed is no longer reported as sent.** If one run
  reached some contacts and failed the rest, and the retry handed the rest to the radio without
  a confirmation, the alert was reported as sent. It now stays "Alert handed off, not
  confirmed"
- **On Apple Watch, a PIN or duress code that could not be saved is reported.** A Keychain
  write that failed was only logged, so setup finished and the watch returned to setup with no
  explanation, and a changed PIN or duress code could disappear: the old one was deleted before
  the new one was added. The Keychain item is now updated in place, so a failed save keeps the
  old code, and setup and the Security screen say "Could not save" instead of carrying on.
  Setup saves the PIN and the duress code together or not at all

### Changed

- **kmpeer 0.1.3, whose calls can be canceled.** When a disarm cancels an escalation on Wear
  OS, a handoff to the phone that is still waiting for Play services to answer now ends at once
- **`:sharedLogic` depends on kotlinx-coroutines.** Cancellation is what stops a send during a
  disarm, and the standard library alone cannot see it. The module still has no HTTP or JSON
  library

## [0.4.5] - 2026-12-03

A watch catching up at launch applies the newest settings, not whichever it read first, and the
phone app no longer writes contact names to its log. The iPhone app's status is accurate: it
says "Saved" only once a channel has been saved, sends a channel saved during a watch switch
right away, and reports a send that cannot start instead of waiting forever.

### Fixed

- **A channel saved while the iPhone switches watches is sent right away.** kmpeer 0.1.0 refused
  a publish made during the switch, so the app showed the channel as not yet sent until its next
  launch resent it. kmpeer 0.1.1 waits for the session to come back instead
- **The iPhone app says "Saved" only once a channel has been saved.** At every launch it resends
  the saved channel to the watch, and that resend ended in "Saved." even on a fresh install with
  nothing saved. Without a saved channel it now says "No channel saved.", and a save shows
  "Saved." at once instead of after the watch connection answers
- **The iPhone UI tests no longer fail at random.** They typed before the field had the
  keyboard, so the URL could arrive as a single character and the save was refused. The test
  for a saved webhook also took the launch resend's "Saved" as proof of its own save, and a slow
  watch connection on CI could outlast its wait. Typing now waits for the keyboard, and that
  test checks the typed URL before saving
- **A watch catching up at launch takes the newest settings.** It applied the first payload it
  held that it could read. A Wear OS watch holds one payload per phone that has published
  settings to it, in no set order, so contacts from a phone the watch was paired with earlier
  could replace the current phone's. It now applies only the one sent most recently
- **The phone app no longer logs contact names.** When a text relayed for the watch failed, the
  log line carried the failure reason, which names each contact the text did not reach. It now
  logs only that the relay failed, as the watch already did
- **The iPhone app stops waiting for a watch connection that never starts.** If
  WatchConnectivity never finished activating, sending a channel waited forever and the status
  stayed at "Connecting to your Apple Watch…" or "Saved. Sending it to your Apple Watch…".
  kmpeer 0.1.2 gives up after 30 seconds, so the status says the channel is saved on the iPhone
  but not yet sent, and why. The next launch sends it again

## [0.4.4] - 2026-12-02

Fixes for five gaps in the alert path. The right PIN can no longer send
an alert on Wear OS after the settings reload, a crash in the middle of a hold still raises the
alert, a storage fault no longer passes for nothing set up, and a failed send is retried until
every channel and contact is reached, on Apple Watch too.

### Fixed

- **The right PIN disarms on Wear OS even after the settings reload.** Launching reloads the
  settings once the phone's copy is caught up, which rebuilt the session behind a hold already in
  progress; the correct PIN or the duress code then went to the new, idle session while the
  alarm stayed set, so the alert went out anyway and a duress alert lost its warning. Codes now
  compare by value, the screen's state follows its session, and the hold gesture always calls
  the current session
- **A crash during an unbroken hold still raises the alert.** The hold had no deadline until it
  ended, so an app that stopped mid-hold sent nothing. The app now keeps a five-minute deadline
  with the system while the hold lasts, renewed every minute, on both watches
- **A storage fault is a failed send, not nothing configured.** A contact or channel that could
  not be decrypted read as never set up, and the breach was marked done without a word. It now
  counts as failed and is retried, on the watch and on the phone that texts for it
- **One success no longer ends every retry.** A webhook getting through stopped the retries of
  a failed text, and one contact reached stopped them for the rest. Retries now continue until
  every channel and contact is reached or the retries run out, and send only to what is still
  owed, so nobody is texted twice. What was reached is kept encrypted between retries
- **Apple Watch retries a failed send.** It used to try each channel once. It now retries on the
  same schedule as Wear OS while the app runs

### Changed

- **kmpeer comes from Maven Central.** It moved to its own repository,
  [chornge/kmpeer](https://github.com/chornge/kmpeer), with its history, and Halotap now depends
  on `io.github.chornge:kmpeer:0.1.0` instead of building it. The sample apps and their checks
  moved with it, so Halotap's CI no longer pairs a second set of simulators for kmpeer's sample
- **The Apple checks run side by side.** The watch tests, the iPhone tests with the launch
  check, and the check between paired simulators each get their own macOS runner instead of
  running one after another, so a pull request waits for the slowest of them, not all three

## [0.4.3] - 2026-12-01

Fixes for three safety gaps. An interrupted hold now gets five minutes to
resume or disarm instead of staying armed with nothing scheduled, the last alert and the
duress code are behind the PIN, and a wrong PIN on Apple Watch no longer leaves the old
wake-up set to raise a false alarm.

### Security

- **An interrupted hold stayed armed forever with nothing scheduled.** A call, a dialog, the
  side button or a palm over the screen ended the gesture without a release, so no challenge
  opened and no alert could go out: covering the screen was enough to end a walk's protection.
  An interrupted hold now stays on watch for five minutes, counted down on screen, and breaches
  unless the user holds again or lets go and disarms. The deadline is handed to the system at
  once, so it survives the app being torn down, and a relaunch comes back with it
- **The duress code could be found out from Settings.** After a duress disarm the watch is idle,
  and Settings opened without a PIN to show the last alert and the duress code. Both are now
  under Security, behind the PIN. The duress code opens Security too, as a decoy that shows no
  alert and no duress code and saves nothing, since "Wrong PIN" would give the duress away;
  changing the PIN with the duress code used to say exactly that

### Fixed

- **A wrong PIN on Apple Watch could raise a false alarm.** A wrong code restarts the ten
  seconds, but the system wake-up and notification stayed set for the old deadline. With
  Halotap as the default responder, the wake-up came at the old deadline and alerted contacts
  while the second try was being typed. Every new deadline is now handed to the system, and the
  wake-up it replaces is canceled

## [0.4.2] - 2026-11-30

Fixes for three bugs found while checking the docs. The Wear OS webhook and Twilio channel
works, a code changed on Apple Watch applies at once, and the duress code stays discreet on
Apple Watch whenever an alert channel is set. Both phone apps now have tests, kmpeer can share
WatchConnectivity with an app's own delegate, and the docs match the code.

### Security

- **A duress breach on Apple Watch placed a visible call.** Every breach dialed the first
  contact, duress included, and the call appeared on the watch in front of whoever was forcing
  the disarm. With an alert channel set, a duress breach now skips the call and reaches
  everyone through the channel. Without one, the call is the only way to reach anyone, so it
  still dials, and the watch's settings warn that the call will show

### Fixed

- **Wear OS could not reach a webhook or Twilio.** The watch app never declared the internet
  permission, so its alert channel could not open a connection and a breach reached contacts by
  text only. It now declares it, and a test on the watch opens a real socket
- **A PIN or duress code changed on Apple Watch took effect only after a relaunch.** Until
  then the watch kept checking the old codes, so the new PIN counted as wrong and two tries with
  it sent an alert. A change now applies at once
- **The Android phone app allowed Android backup**, though the privacy policy said backup was
  off. Its settings were encrypted under a key that never leaves the phone, so a backup held
  nothing readable, and now it holds nothing at all

### Added

- **kmpeer passes WatchConnectivity calls it does not handle to the app's own delegate.**
  `Kmpeer.start(receiver, forwardingTo)` on Apple keeps an app's `sendMessage`, transfers and
  reachability working alongside kmpeer, which WatchConnectivity's one-delegate rule used to
  prevent
- **Tests for both phone apps:** the Android setup screen's warnings, contacts, message
  preview, alert channel and texting permission, and the iPhone app's channel screen
- **A "Try it" section in the README**, and a device matrix in the hardware test plan saying
  which watches to test on

### Changed

- **The release workflow publishes a draft first** and attaches the APKs before publishing, so
  release immutability can be turned on
- **The Android phone app calls it an alert channel**, as the iPhone app and the docs do, and no
  longer mentions Apple Watch, which it does not serve
- **The Apple pair checks wait out the watch's first sync** instead of reinstalling apps during
  it, which on slow CI runners kept the check going for up to an hour
- **`make wear-avd` and `make android-avd` pick emulator images for the host**, so they work on
  Apple Silicon
- **The README, kmpeer's README, PRIVACY.md and CONTRIBUTING.md** were checked against the code
  and corrected, and the kmpeer demo now publishes its accent to its own path, as last write wins
  requires

## [0.4.1] - 2026-11-29

The release 0.4.0 should have been. v0.4.0 reached TestFlight but stopped before its GitHub
release, so it has no release page and no APKs. This one carries both. The app is unchanged.

### Fixed

- **The release refused correctly signed APKs.** Before publishing, the release checks that
  both APKs are signed with Halotap's key, by reading the certificate digest `apksigner`
  prints. Build-tools 37, now on the runner, labels that line `V2 Signer:` where earlier
  versions printed `Signer #1`, so the check found no digest and stopped the release. It now
  reads every certificate digest line, whatever its label, and requires each one to be
  Halotap's key, so an APK carrying a second signer still fails

## [0.4.0] - 2026-11-29

A Wear OS watch that cannot text now texts through its phone and hears back whether it did.
Changing a code asks for the current PIN on both watches, the iPhone shows when the Apple Watch
has its channel, and each release carries signed Android APKs that install without Play.

### Added

- **A Wear OS watch with no radio texts through the phone.** Most Wear OS watches cannot send a
  text, and neither can an LTE one without a line or the SMS permission, so on them a breach
  used to text no one. Such a watch now hands the breach to its phone
  over the Data Layer, and the phone texts the contacts, once per breach however often it is
  handed over. It works in Bluetooth range or with both devices online. A handover that arrives
  late is still sent, with the time the alert was raised added. The phone asks for permission
  to text, in its setup screen, and reports back once it has, so the watch's alert screen says
  whether the contacts were texted or could not be reached
- **The iPhone shows when the Apple Watch has the channel.** WatchConnectivity only reports a
  send accepted for delivery, so the iPhone could only say the watch would get it "the next
  time Halotap runs there". The watch now confirms each channel it applies, and the iPhone
  says "On your Apple Watch" once it has
- **The watch says what a breach will do.** Wear OS settings now read "Texts 2 contacts from
  this watch", "through your phone", or, in red, that the watch cannot text and the phone is
  not allowed to, or that there is no one to text

- **Android builds install without Play.** Each GitHub release now carries a signed APK for
  the phone and one for the watch. Releases had built only unsigned bundles, which install
  nowhere, because no signing key existed. The release workflow pins the key's certificate
  digest and fails a release signed by any other key, since Android refuses an update signed
  differently from the installed app and everyone on the previous release would be stranded

### Fixed

- **Anyone holding the unlocked watch could replace its codes.** Changing the PIN, or setting,
  changing or removing the duress code, now asks for the current PIN first, on both watches.
  Without that, someone could set codes of their own from Settings and defeat the duress code
  on the next walk. A wrong entry adds to the same persisted, doubling wait as standing down an
  alert, so guessing there is no cheaper, and the duress code does not open it
- **The phone app offered a PIN that did nothing.** Its setup screen had a "Disarm PIN" card
  that saved a PIN on the phone, which nothing reads, since the PIN deliberately stays on the
  watch, and said "No PIN set. The watch cannot arm." when the watch's own PIN was set. The
  card is gone, and a PIN an earlier version saved on the phone is cleared at launch, as the
  duress code already was
- **A channel set on the iPhone right after installing waited for its next launch.**
  WatchConnectivity refuses a context until it has seen the watch app installed, which takes a
  few seconds, so the iPhone said "not yet sent" and only sent it the next time it was opened.
  It is now held and sent the moment the watch app is there, as the Data Layer does on Wear OS
- **A Wear OS settings editor had no way out.** Once "Change PIN" or a duress option was
  tapped, the only exit was finishing it. A swipe back now returns to Settings

## [0.3.0] - 2026-11-28

An iPhone app joins the two watches, to set the alert channel an Apple Watch cannot set itself,
synced to the watch by the new kmpeer module. Both watches gain a watch-face shortcut and an
alert message the user writes, and on Wear OS a disarm can no longer recall or drop an alert.

### Added

- **An iPhone app, for the one thing an Apple Watch cannot do itself.** An Apple Watch breach
  used to dial one contact and nothing else, because the bring-your-own channel (a webhook or
  the user's own Twilio account) had no way in: nobody can type a URL or an auth token on a
  watch. `iosApp/` is a single screen for exactly that. It saves the channel, sends it over
  WatchConnectivity, and the watch writes it into the Keychain the breach path already reads.
  Its settings now show which channel it holds, or in orange that it has none.

  **It owns nothing else.** Contacts, the alert message, the PIN and the duress code stay the
  watch's own, because the watch can set all four itself, and a field with two writers is how
  the duress code once got silently deleted. `SettingsSync.encodeChannel` sends the endpoint
  alone, and `apply` now reads an absent contact list as "not the sender's to say" rather than
  "cleared". The watch still installs and runs with no iPhone app
  (`WKRunsIndependentlyOfCompanionApp`); the App Store record is now the iPhone app, carrying
  the watch app inside it, which is free to change because nothing has been uploaded yet.

- **kmpeer, phone-to-watch sync as its own module.** One Kotlin API (`publish` and `received`,
  last write wins) over the Wearable Data Layer and WatchConnectivity, with the Apple side
  written in Kotlin/Native so a KMP app gets both from `commonMain`. Wear OS now syncs through it
  too, with no change in behavior. All 55 Wear instrumented tests pass, including the 7 real
  `DataMap` round trips. It imports nothing from Halotap, so it can leave as its own library
  once it has run between real paired devices. It caught four silent failures on the way:
  - Apple's wire format cannot tell an `Int` from a `Long`, and `apply` read the version
    `as? Int`, so every payload would have been refused.
  - Kotlin/Native's bridged maps and lists serialize to a binary property list that cannot be
    read back.
  - Any `NSNumber` held in Kotlin turns a Boolean into the integer 1 on the wire.
  - Kotlin/Native's variadic `NSLog` segfaults on a Kotlin string, which crashed the watch the
    moment it had applied its first channel. This was found by `make pair-check`.

- **`make pair-check`**, the iPhone-to-watch path end to end on paired simulators. The iPhone
  clears the channel, then sets one, and after each step the relaunched watch must report what
  its Keychain holds.

- **A way in from the watch face on both platforms.** The app could only be opened by finding
  its icon, which on a watch means scrolling a grid in the dark at the moment somebody has
  decided to walk home a different way. Wear OS now has a tile, one swipe from the face;
  Apple Watch has a WidgetKit complication, one tap, in the circular, corner, rectangular and
  inline families. Tapping either opens the hold screen.

  **Neither shows whether the watch is armed, and that is the decision rather than an
  omission.** A tile or complication reading ON WATCH would be the most useful thing on that
  screen and the most dangerous: neither surface decides when it is redrawn, the system does,
  and WidgetKit budgets reloads outright. The only thing either could honestly promise is that
  its text was true at some point, and a face still reading ON WATCH over a session that ended
  twenty minutes ago is a lie exactly where somebody would rely on it. The app is the only
  honest answer to "am I covered". The tile's rendered words are asserted in a test, so adding
  state has to break it and be argued for; the complication serves a single timeline entry with
  a `.never` reload policy for the same reason.

  It also removes the reason to leave the app open through a walk, which on Wear OS means
  `FLAG_KEEP_SCREEN_ON` draining a battery whose failure mode is that no alert is sent at all.

  On Wear the tile is ProtoLayout, because the system renders tiles in its own process, and its
  colors are read from `Ui.kt` rather than written out again so it cannot drift from the screen
  it leads to. On Apple Watch it is WidgetKit rather than ClockKit, which is deprecated for new
  work from watchOS 9, and the extension links no `SharedLogic`: it holds no state and answers
  no questions, so the Kotlin framework stays out of a second bundle. Its version comes from the
  same generated `Version.xcconfig` as the app, because an extension whose version disagrees
  with its container is rejected at upload.

- **The alert message is the user's to write.** What the contacts receive was three fixed
  sentences compiled in. They are deliberately clinical, which is right as a default and wrong
  as the only option: the useful things are the ones the app cannot know, like who to call
  first, which way the walk home goes, or what name the recipient will recognize. It is also
  the only part of this app a stranger ever reads, and they read it once, having just been told
  that someone they care about may be in trouble.

  Written on the phone, where there is a keyboard, and pushed to Wear OS with the contacts and
  the endpoint. Apple Watch has no companion at all, so it edits its own copy in its own
  settings screen, by dictation or Scribble. Both editors preview the finished text for all
  three breach reasons before it can be saved, and Wear OS shows the current wording read-only
  so it can be checked without going to find the phone. Empty means the built-in wording, so
  improving the default still reaches everyone who never wrote their own.

  **A duress breach always carries its warning, custom message or not.** "They are being forced
  to disarm and cannot speak freely" is not a description of the alarm, it is an instruction to
  whoever is reading: do not call back expecting a normal conversation. The recipient cannot
  infer it, and the user cannot be relied on to have thought of it, because they wrote their
  message calmly months earlier and duress is the case where being misread costs the most. It
  is appended rather than replaced, and both previews show it, so it is visible rather than
  discovered.

  Capped at 280 characters: two concatenated SMS segments with the duress warning still able to
  fit. Over-long text is trimmed rather than refused, because on a watch it arrived by
  dictation and losing the whole thing at the moment of saving would be worse. The editors show
  the count and preview exactly what survives.

- **UI tests on both watches.** The two worst bugs this project has had were both invisible to
  the state machine and obvious on the screen. The duress code is meant to draw an ordinary
  disarm and alert silently; on Apple Watch the escalation was hung off the red alert view,
  which a duress breach never draws, so it showed a perfect disarm and sent nothing at all.
  `StandbySession` was right the whole time. Nothing until now said what was *drawn*.

  Wear OS uses Compose UI tests with the clock frozen, which is what lets the duress invariant
  be asserted as an equality rather than a resemblance: the rendered tree after a duress code
  and after a real disarm must match exactly, position for position. watchOS uses XCUITest,
  which does now run on the watch (`XCUIAutomation` ships for the watch simulator), and
  asserts the same invariant through what another process can see: the same banner, a return
  to idle rather than an alert, and an alert record in settings afterwards proving the alarm
  was raised anyway.

  Twelve tests on Wear OS, eight on watchOS, covering first-run setup, arming, the challenge,
  both disarm codes, running out of attempts and the way back out of an alert. Each claim they
  exist to defend was checked by breaking the app three ways (drawing duress differently,
  letting duress alert nothing, moving the interrupted-hold restore into an effect) and
  confirming exactly one test failed each time.

### Fixed

- **On Wear OS, disarming could recall an alert that was still being sent, and a second breach
  could be dropped.** Every breach's escalation shared one WorkManager name. Disarming any later
  challenge canceled that name, so a duress or wrong-code alert still retrying after a failed
  send was quietly withdrawn, which is the case `challengeOpened` already promised to protect.
  And because that name was enqueued with `KEEP`, a breach that happened while an earlier send
  was still retrying was never sent at all.

  Each breach now has its own work name, keyed on its token. `KEEP` still stops the alarm and the
  running app from sending the same breach twice, a disarm cancels only its own challenge's work,
  and the on-screen result is found by tag and still matched on the token. Both failures were
  reproduced in `BreachCoordinatorTest` before the fix.

- **Apple Watch threw away its notification permission, so refusing it quietly withdrew the
  one guarantee that platform makes.** Setup asked with a completion handler of `{ _, _ in }`
  and nothing read the settings back afterwards. That notification is the only part of the
  breach machinery that works with the app dead, and "a breach is guaranteed to be noticed on
  Apple Watch" rests on it entirely. Tapping Don't Allow made that sentence false with nothing
  on screen to say so. The development simulator was found in exactly that state: refused, and
  nothing anywhere had noticed.

  Settings now says what the notification will do, straight after the contacts and in the same
  register as "No one will be alerted yet": "On", or what refusing it costs. A watch that never
  answered the prompt gets a button to ask, because that prompt can still be shown; one that
  refused is told to turn it on in notification settings, because watchOS shows the prompt once.
  The answer is read back from the settings rather than taken from the prompt's Bool, since
  "allowed, with alerts turned off" is a yes that never reaches the wrist.

  The reading is `NotificationReach`, built from two raw values because `UNNotificationSettings`
  has no public initializer, so every case is unit tested without a prompt. The three live
  states were also checked on the simulator by answering the real system prompt: refused, never
  answered and then allowed from the new button, and allowed.

  **Not done: the time-sensitive interruption level.** A Focus can hold the notification back,
  and `.timeSensitive` exists to get past that, but it needs an entitlement. Whether a free
  Apple ID can sign it is unclear, and so is what happens without it: the notification may
  not appear at all, which is the worst outcome on offer. Both are questions for
  a real watch and are in `docs/hardware-test-plan.md`.

- **Wear OS asked for notification permission nowhere, so the one notice that admits the app
  stopped covering you could never appear.** `POST_NOTIFICATIONS` was declared in the manifest
  and never requested: `MainActivity` registered a single-permission launcher and used it for
  `SEND_SMS` only. From API 33 an ungranted `notify` is not an error, it is dropped, and a fresh
  install on a Wear OS 4 watch confirms it: `granted=false`, and the appop reads `ignore`.

  What that silenced is `BootReceiver`'s "Halotap stopped watching. The watch lost power while
  on watch. No alert was sent." A watch dying mid-walk is the most ordinary failure this app
  has, and that notice is the only thing that tells anyone it happened. Someone could believe
  they were covered for an entire walk and never learn otherwise, which is the exact failure the
  notice was written to prevent.

  Both permissions are now requested together, up front, for the reason the SMS one already
  was: a receiver running after a reboot has no screen to ask on. The set lives in
  `permissionsNeeded(sdkInt)` rather than inline, so the API 33 branch is testable on one watch
  and so adding a prompt has to be a decision rather than a drift.

### Changed

- **Both phones validate a channel through the shared `ChannelForm`.** The rules were the
  `require`s in `HttpEscalationConfig`'s constructors, which Swift cannot catch: a Kotlin
  exception reaching Swift is a crash. Android uses the same form, so the two phones cannot
  disagree about what a valid channel is.

- **The standby screen reaches escalation through a `Breaches` interface.** It depended on
  `BreachCoordinator` directly, which schedules a real exact alarm and enqueues real work, so a
  test that armed the watch had to either let that alarm fire into a genuine escalation attempt
  or say nothing about whether an alert was raised at all. Saying nothing is not an option for
  the duress tests, where "it alerted" is half the assertion. The interface is the five calls
  the screen makes and nothing more.

- **The Apple Watch settings button announces itself.** It is an SF Symbol with no text, so it
  had no accessibility label and VoiceOver read nothing for it.

- **Two DEBUG-only launch hooks on watchOS**, collected in `UITestHooks` so the whole test-only
  surface is one file. `uiTestReset` clears the Keychain and the app's defaults, because the
  Keychain outlives deleting an app and the second test to run would otherwise find the PIN the
  first one chose. `uiTestSlowMotion` stretches the standby screen's timings, because XCUITest
  taps a watch simulator at about a second and a half per key and polls for an element about
  once a second: at full speed a four-digit PIN does not fit in the ten-second window, and the
  600ms disarm confirmation can pass between two looks. Neither is compiled into a release
  build, and the one UI test that opens a challenge without typing into it runs at full speed.

## [0.2.4] - 2026-11-05

The build again. The app is unchanged.

### Fixed

- **Resolving the watch simulator failed intermittently, and took the Apple job with it.**
  `xcodebuild -showdestinations` sometimes reports no destinations at all, most often right
  after xcodegen rewrites the project, which happens before every watch target. So the second
  watch target in a job could be told there are no simulators on a machine that plainly has
  them, which is how the watch tests failed with "no watchOS simulator destination" moments
  after the build had succeeded against one. Retrying was already in place and was not
  enough. The resolver now falls back to `xcrun simctl list devices --json`, a separate
  mechanism that does not depend on xcodebuild's state, and whose JSON names the runtime
  outright so none of the section-tracking that made the plain-text listing unsafe applies
- **The Xcode project was regenerated before every watch target, which is what triggered
  that.** `watch-project` was a phony target, so `make watch-build` and `make test-watch`
  each rewrote the project, and it is the rewrite that leaves `-showdestinations` briefly
  unable to answer. It is now driven by file dependencies and regenerates only when
  `project.yml`, the generated `Version.xcconfig`, or the contents of `Sources` or `Tests`
  change. Those last two are listed as directories deliberately: `project.yml` globs them, so
  adding or removing a file still has to regenerate the project or it would never be
  compiled, while merely editing an existing file does not

### Changed

- **A merge no longer runs the whole suite a second time.** `build.yml` lost its `push` to
  main trigger. A pull request is checked against `refs/pull/N/merge`, which is main with the
  branch already merged in, so the exact tree that becomes main has been built and tested
  before the merge button is available, and running it again on the resulting commit cost
  about half an hour of emulator and macOS runner time per merge while being unable to fail
  unless the first run was wrong. This depends on main staying protected, since `build` is a
  required check and nothing else would examine a direct push; `workflow_dispatch` covers
  running the suite against main by hand
- **The README badge tracks the release workflow.** With no push trigger, no run of
  `build.yml` is attributed to main at all: a pull request run carries the branch it came
  from, and a run called by a release carries the tag. The old `?branch=main` badge would
  have read "no status" forever. The release workflow runs the same suite through
  `workflow_call` before publishing, so a green badge means the last release built and
  published cleanly

## [0.2.3] - 2026-11-05

Still the build; the app is unchanged. This one unblocks ever shipping the watch app at all.

### Fixed

- **No Apple Watch build for real hardware could link, signed or not.** A device build targets
  arm64 and arm64_32 together (Series 9 and later alongside everything from Series 4), and
  the pre-build script staged exactly one Kotlin slice, so the linker discarded it with
  `ignoring file SharedLogic... found architecture 'arm64_32', required architecture 'arm64'`
  and the whole app failed to link. That blocked the release's device build and would have
  blocked every TestFlight upload. `:sharedLogic` now also assembles an XCFramework, and the
  device path stages the fat watchOS slice out of it, which carries both architectures. The
  simulator path still builds the single slice it needs: linking four to use one would make
  the inner loop several times slower for nothing
- **The unsigned release build used a signing mode the device SDK refuses.** It passed
  `CODE_SIGN_IDENTITY=-`, which is fine on the simulator and rejected on device hardware:
  Xcode 26 says "Ad Hoc code signing is not allowed with SDK 'watchOS 26.5'" and Xcode 16
  fails the same build on entitlements wanting a development certificate, so that branch had
  never worked on any toolchain. It now builds with signing off, which is sound because
  nothing is uploaded from it and the entitlement regression it was guarding against is
  caught by `make test-watch`, which signs ad-hoc on the simulator. `make watch-build-device`
  carried the same fault and is fixed with it

## [0.2.2] - 2026-11-05

The release pipeline again; the app itself is untouched.

### Fixed

- **A release would have published bundles nobody can install.** Without signing credentials
  the release build still succeeds, but it produces *unsigned* bundles, and those were
  attached to the GitHub release. No device installs an unsigned bundle, so offering one from
  a safety app's release page invites somebody to sideload it and conclude the app is broken.
  They are still built and kept as a run artifact for the maintainer; only signed bundles are
  published now

### Changed

- **Release notes are the headlines, not the whole changelog entry.** The entries here explain
  what broke and why each fix has the shape it does, which is worth keeping and far too long
  for a release page: 0.2.1 alone ran to 2,600 characters. `scripts/release-notes.py` derives
  the notes instead: the section's own summary, one line per change taken from the bolded lead
  each bullet already opens with, and a link to the full entry. Nothing new to write and no
  second copy to drift, because the short form is generated from the long one

## [0.2.1] - 2026-11-05

No change to what the app does. Everything here is the build and release machinery, fixed
after the first public CI run exposed it.

### Fixed

- **The watch build pinned a simulator that only existed on one machine.** `make watch-build`
  asked for `Apple Watch SE (40mm) (2nd generation)` on watchOS 11.5; the CI runner ships
  Xcode 26.6 with `Apple Watch SE 3` on watchOS 26.x, so every Apple job failed before
  building anything. The destination is now resolved at run time from
  `xcodebuild -showdestinations`, taking the newest watchOS runtime: asked of the tool that
  owns the answer rather than parsed out of `simctl list devices`, whose runtime-grouped text
  has to be section-tracked to tell a watch from a phone. Getting that wrong handed xcodebuild
  an id it did not recognize, and it silently fell back to an **iPhone** destination
- **A two-architecture build could not link the one Kotlin slice.** That iPhone fallback built
  `arm64 x86_64` while the pre-build script stages exactly one slice, so the link failed with
  `ignoring file SharedLogic... found architecture 'arm64', required architecture 'x86_64'`.
  Simulator builds now pin `ARCHS` to the host and `ONLY_ACTIVE_ARCH=YES`, so the slice and
  the link agree whatever destination resolution does
- **The check that the shared framework is linked in had never passed.** It looked for
  `Halotap.app` under `watchApp/build`, where `xcodebuild` was not writing it, and then ran
  `nm` against the app's main binary, which from Xcode 15 on is a ~44KB launcher stub holding
  none of the symbols. Output is now pinned with `-derivedDataPath`, and the check scans
  `Halotap.debug.dylib` too. As a side effect `make clean` finally removes the build
- **A documentation-only pull request could never merge.** `build` is a required status check,
  and the `pull_request` trigger carried a `paths-ignore` for `**.md`, and a workflow a path
  filter skips never reports its check at all, so it sat "Expected" forever. The trigger now
  always runs and a `changes` job decides whether the expensive jobs are worth starting, so a
  README edit still skips the macOS runner and the Android emulator while `build` reports
- **Consecutive patch releases produced a duplicate versionCode.** `major*10000 + minor*100 +
  patch` with wear at `+1` meant wear 0.2.0 and phone 0.2.1 were both 201, which Play rejects
  for one `applicationId`. Patches are now spaced ten apart: 0.2.1 is 2010/2011

### Changed

- **The demo's captions name the platform rather than the device.** They read Wear OS
  (Android) and watchOS (Apple), so it is unambiguous which half is which

## [0.2.0] - 2026-11-03

### Fixed

- **A phone sync silently deleted a duress code set on the watch.** The duress code traveled
  in the sync payload, and the watch applied it unconditionally, so every push rewrote the
  field from the phone's copy, which for most users is nothing. Set a duress code on the watch,
  add a contact on the phone, and the code was gone with nothing said, leaving the user
  believing they had one that would quietly raise the alarm under coercion. The field had two
  writers and no way to order them; the Data Layer redelivering an old payload on reconnect
  could clobber a newer watch-local change as well. Each watch now owns its duress code
  outright, exactly as it already owned its PIN and as Apple Watch always did, having no phone
  companion. The phone's duress control is gone and any copy it still holds is dropped on next
  launch: a secret at rest on the one device that never checks it. The payload version is
  bumped to 2 so a not-yet-updated watch *refuses* a new phone's payload rather than reading
  the missing key as "cleared": stale contacts are visible on the watch's own settings screen,
  a deleted duress code is not
- **Letting the watch sleep extended the challenge deadline indefinitely, and suppressed the
  alert entirely.** Apple Watch measured every deadline on `DispatchTime.now().uptimeNanoseconds`
  (`mach_absolute_time`), which does not advance while a Darwin system is suspended. A watch
  suspends seconds after the wrist drops, which is exactly what happens when it is taken or
  dropped, so the ten-second challenge was ten seconds of *awake* time. Measured on an ordinary
  host, that clock had lost 24.6 of the 25 hours since boot: 96% of elapsed real time.
  The worse half was not the stretched countdown. `escalateMissedBreach` compares the stored
  deadline against a fresh reading of the same clock, so when the scheduled session relaunched
  the app at the real deadline, the clock reported two seconds elapsed, the deadline still
  looked to be in the future, and nothing was escalated: the wrist buzzed and the app reported
  there was nothing to report. The two-minute "too old to send" guard was misread the same way,
  in the opposite direction. The clock is now `CLOCK_MONOTONIC_RAW` (equivalently
  `mach_continuous_time()`), which counts sleep and still resets on boot, so the armed-marker
  staleness bound and the stand-down penalty guard keep working unchanged. Wear OS was never
  affected: `SystemClock.elapsedRealtime()` counts sleep. **This makes the app fire more
  readily than it did**: a true ten seconds of real time rather than ten seconds of screen-on
  time, which is the documented intent, but expect false alarms to rise relative to the buggy
  behavior. `DEFAULT_GRACE_MILLIS` is left at 10 s deliberately, so the clock change can be
  measured on its own. See `docs/clock-measurement.md`
- **The duress code raised no alarm at all on Apple Watch.** Escalation was started from the
  red alert branch of the standby view, and a duress breach is drawn as an ordinary
  "Disarmed" screen, which is the entire point of it, so that branch never rendered and
  nothing was ever sent. Entering the duress code under coercion showed a convincing disarm
  and told nobody. The escalation now hangs off the session state rather than off a view
  branch, so every breach reaches it however it is drawn. Wear OS was unaffected
- **One breach could escalate twice on Apple Watch.** A breach missed while the app was closed
  started an escalation directly *and* set the state that made the alert screen start another.
  The second found a call already in progress, recorded "Could not reach contacts", and
  overwrote the alert record of the call that had actually gone through, so a user who was
  reached was told they were not. There is now a single trigger, and it dedupes on the breach
  token exactly as the Wear OS worker does, using shared code so the two cannot drift
- **The escalation retry ladder could never run.** The Wear worker recorded a breach as handled
  before returning `Result.retry()`, so the retry hit its own deduplication check, reported
  success and sent nothing. A breach that failed because there was no signal (the case the
  worker exists for) was dropped after one attempt. The token is now recorded only once no
  further attempt is coming
- **Re-arming could abandon an alert that had not got out.** Opening a challenge canceled the
  escalation work, which with the retry ladder working means discarding a pending retry for an
  alert that never reached anybody. Nothing needed canceling: `KEEP` already ignores finished
  work, and the alert screen now matches the worker's result on the breach token instead of
  taking whichever run finished last
- **`occurredAtMillis` was not a timestamp on Apple Watch.** Wear OS sent milliseconds since
  the Unix epoch; the watch sent milliseconds since it last booted (a number in the thousands)
  in the same field, to the same webhook, for the same event. Every deadline in the app is
  monotonic on purpose, and this one value is the exception because it leaves the device. It is
  now the wall clock on both platforms, and the contract is written on the field
- **The stand-down delay reset when the app was killed.** The doubling wait between wrong
  stand-down codes lived in fields on the session, so force-quitting and reopening handed back
  a fresh set of attempts, and on watchOS the Digital Crown suspends rather than quits, so
  relaunching is the ordinary way to leave the app. The wait and the failure count now persist
  (SharedPreferences on Wear OS, `NSUserDefaults` on watchOS). A deadline written before a
  reboot is discarded rather than honored, since it is a monotonic reading and would otherwise
  lock the user out of their own alert screen; the failure count survives, so a reboot buys one
  immediate attempt rather than a fresh ladder
- **An unconfirmed hand-off was retried.** A text sitting in the radio queue with no signal, or
  a watchOS call placed through `openSystemURL`, reported `Unconfirmed`, which fell through to
  the retry branch. Retrying cannot rescue a send already on its way; it queues a second text
  to the same person and dials them again. Only `Failed` is retried now
- **A canceled escalation was recorded as a channel failure.** `Escalator` caught `Throwable`,
  which swallowed coroutine cancellation: the remaining channels were reported as tried when
  the escalation had actually been abandoned

- **The alert screen was a dead end.** `Breached` had no exit, so once an alert went out the
  app was stuck on it: on watchOS the Digital Crown only suspends, so leaving and reopening
  came straight back to the same red screen, and on Wear only a force-stop cleared it. The
  screen now offers "I'm safe", which takes the disarm PIN and returns to standby. The alert
  has already been sent and this does not un-send it; it gates on the real PIN so whoever
  caused the breach cannot clear it, and refuses the duress code, which exists to fake a
  disarm and has nothing left to fake
- **A scheduled extended runtime session could lose its background privileges.** The haptic it
  played used `notifyUser(hapticType:)`, which watchOS ignores while the app is in the
  foreground. That is the usual case, since the deadline runs out while the user is at the keypad.
  The system read that as an alarm that never played and offered the user a prompt to disable
  the app's background tasks, which would have taken watchOS durability with it

### Security

- **Stored values are now bound to the slot they belong in.** Every setting was sealed under
  one Android Keystore key with no additional authenticated data, which made the ciphertexts
  interchangeable: someone with filesystem access on a rooted device could copy the `duress`
  blob over `secret` without reading either, turning the duress code into the real disarm code
  and the real PIN into a silent alarm. That defeats the one feature built for a user being
  coerced. Each value now carries its preference key as AES-GCM AAD, so a moved blob fails its
  tag and reads as absent; contact keys carry their index, so contacts cannot be reordered
  either. Values written before this are read once in the old format and rewritten bound

### Added

- **`AppClock`, so which clock the watch reads is a named decision rather than a private
  function in whichever view needed one first.** It had been a file-level `private func` in
  `StandbyView`, which is how a load-bearing choice ended up undocumented and untestable. Three
  tests now pin it: that it agrees with the sleep-counting clock, that it is never behind the
  uptime clock, and that it is not the wall clock. Reverting the wiring fails the first with a
  42-hour discrepancy
- **`StandbySession.CLOCK_CONTRACT`**, stating what every `nowMillis` parameter requires of its
  clock (monotonic, not user-settable, counts time spent asleep, resets on boot) and referred
  to from the doc comments that previously said only "monotonic", which was true of both
  candidate clocks and therefore distinguished nothing
- **A Debug-only clock probe**, reachable from Settings on the watch, sampling the app's own
  clock against every raw clock watchOS offers on each scene-phase change and persisting the
  samples so they survive the suspension being measured. It reports PASS, FAIL or INCONCLUSIVE,
  the last because a clean reading over a gap the watch stayed awake for proves nothing, and
  reporting that as a pass would retire the question wrongly. Compiled out of Release entirely,
  which is asserted by checking the shipped binary for its strings

- **A record of the last alert, which standing down cannot erase.** Written when the alert
  goes out, shown in Settings, and stored the same way the PIN is: encrypted under a Keystore
  key on Wear OS, in the Keychain on watchOS. The alert screen was previously the only sign an
  alert had ever happened, and that screen can be cleared with the PIN or simply by
  force-quitting; afterwards the user had no way to tell whether their contacts were told.
  There is deliberately no API to erase it. It holds the time, the reason and the delivery
  outcome, never phone numbers, the message body or anything about who was contacted
- **A growing delay between wrong stand-down codes.** Two seconds after the first, doubling to
  a minute. Four digits is only ten thousand guesses, and what they would buy is clearing the
  record above. Deliberately a delay rather than an attempt limit: nothing worse remains to
  trigger once the alert is sent, so locking a safe user out of their own watch would be the
  worse failure. Digits typed during the wait are swallowed rather than queued, so the wait
  cannot be spent on a code entered before it ended
- **A countdown on the disarm screen.** A bar above the keys drains over the ten seconds and
  turns red near the end, so the window is visible rather than guessed at. It is read from the
  same deadline the session breaches on, so what the screen shows and what actually happens
  cannot drift apart, and a wrong first entry refills it along with the fresh ten seconds.
  Deliberately a length rather than a ticking number: easier to read at a glance in the dark,
  and the question is whether there is time to finish typing, not which second it is
- **Phone-to-watch sync.** Emergency contacts, the alert endpoint and the duress code now
  travel from the phone to the watch over the Wearable Data Layer. Until this existed the
  watch had nobody to alert, because neither Wear OS nor watchOS has a contact picker, which
  made the entire escalation path moot. The disarm PIN deliberately does not travel: the
  watch asks for its own on first run, and it is the one secret that should not move between
  devices. A catch-up read on launch covers a watch that was off or installed afterwards
- **A duress code.** An optional second code that shows the identical "Disarmed" screen and
  silently alerts instead, for when someone is standing over the user. It is checked before
  the attempt counter, so it never shows "Last try" and cannot be told apart by counter or
  timing, and it is refused at setup if it matches the disarm PIN, where it could never fire
- **Durable escalation.** A breach now happens whether or not the app is alive. Opening a
  challenge schedules an exact alarm; a receiver hands the sending to WorkManager, which
  retries and outlives the process. Previously the alert was sent from inside the UI, so
  powering the watch off during the challenge meant no alert was ever sent
- **A notice after power loss.** If the watch dies with a session open (the battery running
  out mid-walk being far likelier than any attacker), the next boot tells the user it stopped
  watching and that no alert was sent. Previously this failed silently: no alert, and the app
  came back to Idle with nothing to say it had stopped covering them. It deliberately does
  not escalate on boot, which could be hours later
- **A low-battery warning** below 15%, stating the consequence rather than just the number.
  It does not refuse to arm: someone walking to their car at 8% needs the app more than
  someone at 80%
- The phone app no longer compiles `:sharedUI` into its APK. It went with the Kotlin
  Multiplatform project template's sample screen and had no call sites left
- **The Apple Watch keeps its own settings.** A Keychain-backed store, on-watch PIN setup
  and an on-watch duress code, so the build no longer ships a compiled-in `1234` and a fake
  contact. Setup is entirely on-device: unlike Wear OS, watchOS needs no companion for it
- **Partial durability on Apple Watch.** A breach now schedules a `WKExtendedRuntimeSession`
  at the deadline, which relaunches the app, plus a local notification that fires whether or
  not the app is running. On relaunch (by the session, a notification tap or the user),
  the app escalates a breach whose deadline passed in the last two minutes, and otherwise
  reports that one was missed. This cannot match Wear OS: watchOS has no `AlarmManager`,
  scheduled sessions need the user to make Halotap their default responder, and a
  notification cannot run code. A breach is guaranteed to be noticed, not sent
- **An on-watch contact picker.** watchOS ships no `ContactsUI`, but `Contacts.framework`
  itself is fully available, so Halotap reads the address book and draws its own list. That
  means the Apple Watch needs no companion app for setup at all, something Wear OS cannot
  do, since it has no contacts access on the watch. A watch that has never been paired has
  no contacts to offer, and the picker says exactly that rather than spinning
- **A shared `PinSetupFlow`**, so the two watches cannot disagree about what setup does. That is
  the same class of drift that once left them on different attempt counts
- Deleted the template's leftovers: the `sharedUI` module (no dependents), the `iosApp`
  sample, `Greeting`, `GreetingUtil` and the unused `Platform` expect/actual. The iOS targets
  went with them, since nothing consumed the framework they produced
- **detekt** across every module, with no baseline, covering the Kotlin that Android lint
  never sees. Instrumented tests for the Android Keystore storage, the armed marker and the
  sync payload, none of which could be tested on the JVM
- `SECURITY.md` with the threat model and an explicit list of what Halotap does *not*
  protect against, plus `PRIVACY.md`, `CONTRIBUTING.md`, a code of conduct and issue templates

### Fixed

- **CI built the watch app in the one configuration that breaks it.** It still passed
  `CODE_SIGNING_ALLOWED=NO` after that was found to strip the keychain entitlement, so it
  would have gone green while producing an app that silently cannot save a PIN. It now builds
  exactly as the Makefile does, and runs the watch and Android device suites: 142 tests that
  previously only ran when somebody typed `make`
- **The PIN could never be changed.** Neither platform had a way to edit it after first run,
  short of clearing app data. A duress code skipped at setup could never be added, and one
  set could never be changed or removed. Both watches now have a settings screen, reachable
  only while idle, driving the same shared `PinSetupFlow` as first-run setup

- The watchOS tests could take down their own runner. A force-unwrap of a nil secret and an
  unguarded `contacts[1]` both raise fatal errors rather than failing, so a single regression
  crashed the process and hid every test after it, which is how the keychain bug below
  initially read as "Executed 1 test". Verified by simulating the regression: the suite now
  reports all 20 results with clean failures instead of dying at the first one
- **The Apple Watch could not save anything at all.** Builds passed
  `CODE_SIGNING_ALLOWED=NO`, which strips entitlements, so the app had no keychain access
  group and every `SecItemAdd` failed with `errSecMissingEntitlement`, silently, because the
  store ignored the status. Setup would have appeared to succeed and the app would have
  reopened unconfigured, forever. Simulator builds are now signed ad-hoc, the app carries a
  keychain entitlement, and failures are logged rather than swallowed
- **The duress code was visible.** Entering it escalated correctly but drew a red "Alert",
  so anyone standing over the user saw exactly what the duress code exists to hide. The
  screen now shows the identical green "Disarmed", clearing after the same delay, while the
  alert goes out underneath. A shared `StandbyAppearance` makes the distinction the state
  machine needs invisible to the UI, and both watches read from it
- **The SMS channel reported deliveries it had not observed.** `sendTextMessage` is
  asynchronous and returns void: it throws only on malformed arguments, never when there is
  no signal, no SIM or no service. Counting a call that did not throw as success meant
  telling someone their emergency contacts had been alerted from a basement car park with no
  bars, exactly the place this app is for. It now supplies the `sentIntent` the platform
  provides for this and waits for the radio's verdict, reporting `Delivered` only on
  `RESULT_OK`, `Failed` with the reason ("no service", "radio off") when the radio says so,
  and `Unconfirmed` when nothing comes back in time. The send path also has its first tests
- The Wear APK declared `SEND_SMS` without marking telephony optional, so Play would have
  inferred that cellular hardware was required and hidden the app from most watches
- One breach could send twice. Both the running app and a fired alarm enqueue the same work,
  and `ExistingWorkPolicy.KEEP` deduplicates against pending work only, not completed work.
  Each breach now carries its deadline as a token the worker records once handled

- An interruption while armed no longer fires a false alarm. A canceled press (an incoming
  call, the screen going off as a wrist drops) was treated as the user letting go, which
  started a silent challenge behind whatever had taken the screen and breached ten seconds
  later, texting the user's emergency contacts while they were simply answering their phone.
  A canceled gesture now keeps the session armed; only a genuine lift releases. An app that
  cries wolf gets uninstalled, which is the worst failure this one has
- The Apple Watch call channel no longer reports success it cannot verify. `openSystemURL`
  returns nothing at all, so a placed call is now `Unconfirmed` rather than `Delivered`, and
  the watch says "Alert sent, delivery unconfirmed". It also refuses to dial when a call is
  already in progress, where the attempt would either do nothing or cut off a call the user
  may be depending on
- An interrupted hold is no longer lost when the app is torn down. An incoming call recreates
  the activity on Wear OS and kills the app outright on watchOS, which left the user silently
  out of standby: no false alarm, but no protection either, and nothing telling them. The
  armed moment is now persisted and restored on launch. It is discarded after an hour, and
  after a reboot, which a monotonic clock reading detects for free: a saved value ahead of the
  current one can only mean the device restarted
- The Apple Watch was running two attempts behind the shared default: it passed a literal
  `maxAttempts: 3` while Wear OS read the shared constant, because Kotlin default arguments
  do not cross into Swift. Both now read the same constants

## [0.1.0] - 2026-10-28

First working build on both watches. Not published to either store yet.

### Added

- **Hold-to-arm, release-to-challenge.** Press and hold the watch face to arm, release when
  safe, then enter a PIN to disarm. Two attempts, ten seconds each, with the deadline
  restarting after a wrong first entry, because fumbling the first try is exactly what someone
  rattled would do. Silence past the deadline also breaches, so a watch that is taken or
  dropped escalates without anyone having to guess wrong
- **Shared state machine** (`StandbySession`) in `commonMain`, driving both watches. It takes
  time as a parameter and performs no I/O, so it is testable without waiting and carries no
  policy about what a breach does
- **Wear OS app** built on Compose for Wear OS, including first-run PIN setup. The PIN is asked
  for twice, because one mistyped during setup is one the user cannot enter under pressure later
- **Apple Watch app** in SwiftUI, standalone (`WKWatchOnly`), driving the same shared logic.
  The UI is native rather than shared because Compose Multiplatform cannot render on watchOS
- **Escalation on breach**, with the platform's own channel always registered and a
  user-supplied one appended rather than substituted, so a mistyped webhook costs a redundant
  alert, never the alarm. Wear OS texts every contact with no tap required, under Play's
  published *Physical safety/emergency alerts* exception. Apple Watch can only place a call,
  to one contact, because watchOS ships no `MessageUI` and cannot send a text at all
- **Bring-your-own alerting** (`HttpEscalationChannel`) via an HTTPS webhook or Twilio
  credentials, which reaches everyone on both platforms. It is written against a small
  `HttpPoster` interface, so `:sharedLogic` keeps no third-party dependencies
- **Phone companion** for onboarding: emergency contacts and the optional alert endpoint.
  This lives on the phone because neither watch can pick contacts: Wear OS has no picker and
  watchOS ships no `ContactsUI`. It uses the system picker intent rather than `READ_CONTACTS`,
  so the app never holds a permission over the whole address book
- **Encrypted settings at rest.** Every stored value is sealed with AES-GCM under a
  non-exportable Android Keystore key. Clearing app data destroys the key and returns the app
  to unconfigured, which is the right failure: better to re-run setup than to arm with a PIN
  nobody remembers setting
- **Makefile** covering both watches, with host-dependent values derived from `uname -m` so the
  same commands keep working on Apple Silicon
- **CI** on every pull request, and a tag-driven release pipeline

### Known gaps

- The Apple Watch app still compiles in a placeholder PIN and contact. It needs a
  Keychain-backed `SettingsStore` and an iOS companion for contact picking
- A breach escalates, but there is no "I'm okay, stand down" path afterwards
- Scheduled alarms do not survive a reboot, so powering the watch off still defeats the
  alert. The user is told on the next boot, but the alert itself is lost
