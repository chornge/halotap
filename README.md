[![Build](https://github.com/chornge/halotap/actions/workflows/build.yml/badge.svg?branch=main)](https://github.com/chornge/halotap/actions/workflows/build.yml)
[![Release](https://img.shields.io/github/v/release/chornge/halotap)](https://github.com/chornge/halotap/releases/latest)

<!-- Store badges go here once the listings exist:
![Play Store](https://img.shields.io/badge/Google%20Play-Halotap-green)
![App Store](https://img.shields.io/badge/App%20Store-Halotap-blue)
-->

# Halotap

A personal-safety app for your wrist. Hold the screen while you walk to your car, and let go
when you get there. The watch then asks for your PIN, and if it does not get the right one in
time, it alerts your contacts.

<p align="center">
  <img src="docs/demo.gif" width="754"
       alt="Halotap side by side, captioned Wear OS (Android) on the left and watchOS (Apple) on the right: hold to arm, release, then enter the PIN before the countdown drains">
</p>

> **Status: pre-1.0.** Both watches work end to end on emulators and simulators: set a PIN on
> the watch itself, add emergency contacts, and a breach alerts them. On real hardware, an Apple
> Watch Series 12 paired with an iPhone has armed, held, breached and called a contact, and
> received the iPhone's alert channel; a breach posting to a webhook has not been checked there
> yet. A Pixel Watch 5 paired with an Android phone has armed, held and breached on time, handed
> the breach to the phone, and received contacts and the alert message from it; a text actually
> sent, by the phone or by the watch's own line, has not been checked there yet. On Wear OS the
> alert survives the app being killed, because a system alarm hands the sending to a background
> worker. On Apple Watch a breach is guaranteed to be **noticed** but not necessarily **sent**:
> watchOS has no equivalent of `AlarmManager`, and that gap cannot be closed. See
> [Open decisions](#open-decisions) and [SECURITY.md](SECURITY.md).

## Try it

- **Wear OS** (Wear OS 3 or later, with an Android 7 or later phone): each
  [release](https://github.com/chornge/halotap/releases/latest) has two APKs. Install
  `halotap-phone-<version>.apk` on the phone, which is where contacts, the alert message and the
  alert channel are set. The watch has no browser, so install `halotap-wear-<version>.apk` from
  a computer: turn on wireless debugging on the watch, then `adb pair`, `adb connect` and
  `adb install`.
- **Apple Watch**: there is no public build. TestFlight builds go to internal testers only,
  so build it from source; see [Building](#building), and for a real watch, "Before the first
  run" in [docs/hardware-test-plan.md](docs/hardware-test-plan.md).

## How it behaves

| State | What it means |
| --- | --- |
| `Idle` | Open, not held. Nothing is being watched. |
| `Armed` | Finger down. This is the walk. |
| `Challenge` | You let go. The secret is owed: two tries, ten seconds each, with a bar draining so you can see how long is left. |
| `Disarmed` | Correct code. Confirms, then returns to `Idle`, ready for the next walk. |
| `Breached` | Wrong twice, the deadline passed, or the duress code was entered. Carries the reason; escalates. |

Silence counts as a breach on purpose: if the watch is taken or dropped, nobody has to guess
wrong for the alarm to matter. A wrong first entry restarts the ten seconds, because fumbling it
is exactly what someone rattled would do.

The **duress code** is an optional second code, for when someone is making you disarm. Entered
instead of the PIN, it shows exactly the same Disarmed screen and returns to `Idle`, while the
alert goes out with a warning that you are being forced. On Apple Watch the alert skips the
call to your first contact whenever an alert channel is set, because the call would show on the
screen; see [Open decisions](#open-decisions). Settings keep the last alert and the duress code
under Security, behind the PIN. The duress code opens Security too, as a decoy that shows no
alert and no duress code and saves nothing, because "Wrong PIN" would give the duress away.

If the watch dies while on watch, no alert is sent: nothing runs on a powered-off device. On
Wear OS, Halotap warns at 15% battery or below and, on the next boot, tells you it stopped
watching rather than letting you assume it had you covered. Apple Watch does neither.

An interruption is not a release. If the screen is taken, by an incoming call or the screen
dimming, the session stays armed rather than starting a challenge nobody can see. It is not a
hold either: an interrupted hold stays on watch for five minutes, long enough for most calls,
and the screen counts them down. Hold again to carry on, or let go and enter your PIN as usual;
otherwise the alert goes out, so covering the screen cannot end a walk's protection. The
deadline is handed to the system at once, so it holds even if a call tears the app down, and a
relaunch comes back on watch with the same deadline, because the armed moment is persisted. That
marker is dropped after an hour or a reboot, so a walk that ended days ago cannot arm the app
behind your back.

An unbroken hold is covered the same way. While you hold, the app keeps handing the system a
deadline five minutes out and renews it every minute, so if the app stops without warning, from
a crash or the system ending it, the alert goes out once that deadline passes. Reopen Halotap
before then and it comes back on watch with that deadline; hold again to carry on.

On Apple Watch, the screen dims a minute or two into a hold, even with the wrist raised, because
a finger held still is not a new touch and watchOS gives apps no way to keep the screen lit. A
dimmed app is not active, so the hold becomes an interruption, and the watch tries to buzz once;
whether watchOS plays a haptic for an app that is no longer active is not yet confirmed. One
press on the dimmed screen carries the hold on. Lowering the wrist and incoming notifications do
not break a hold by themselves. Wear OS keeps the screen on while Halotap is open, so dimming
does not break a hold there; that is not yet checked on a real watch.

A dimmed screen shows the time the alert goes out instead of the countdown, because watchOS
redraws a dimmed app only about once a minute. Apple Watch Settings shows the last broken hold:
when it broke, what watchOS reported (the screen dimmed, Halotap was sent to the background,
Halotap was paused with the screen lit, or Halotap restarted), and how long Halotap took to be
active again. A hold that breaks with no call or notification to blame can be traced from there.

Disarming does not close the app. It could on Wear OS, but watchOS has no API for an app to
terminate itself: `WKApplication` exposes no such call, and Apple's guidelines tell apps never
to quit themselves. So both platforms return to `Idle` instead. Identical behavior is worth more
than Android's ability to finish its own task.

## Layout

```
sharedLogic/   Kotlin Multiplatform. The state machine, shared by both watches.
wearApp/       Wear OS app (Compose for Wear OS).
watchApp/      Apple Watch app (SwiftUI), and the Xcode project for both Apple apps,
               generated by xcodegen from project.yml.
androidApp/    Android phone companion for Wear OS: contacts, alert message and alert
               channel, and texting for a watch that cannot text.
iosApp/        iPhone companion for Apple Watch: the alert channel, and nothing else.
```

The two phone apps are deliberately not alike. Wear OS cannot pick contacts or take a sentence
on the watch, so its phone owns contacts, the alert message and the alert channel. Apple Watch
can do the first two itself, so its iPhone app owns only the alert channel, the one thing nobody
can type on a watch, and the watch keeps everything else. Each field has exactly one writer
either way, which is the rule the duress code taught (see [Setup](#setup)). The Apple Watch app
still installs and runs with no iPhone app at all. There is no shared-UI module.

**[kmpeer](https://github.com/chornge/kmpeer)** carries the settings on both platforms: one
Kotlin API over the Wearable Data Layer and WatchConnectivity, with the Apple side written in
Kotlin/Native. It started in this repository and since 0.4.4 is its own library,
`io.github.chornge:kmpeer` on Maven Central, which Halotap depends on like any other app.

**Why the UI is not shared.** Compose Multiplatform cannot render on watchOS. So `sharedLogic`
holds everything that matters (arming, timing, secret verification), while Wear OS uses
`androidx.wear.compose` and Apple Watch uses SwiftUI. Each watch draws; neither decides.

## Building

Requires macOS with Xcode and its iOS and watchOS simulator runtimes, even for `make test`,
which runs the shared tests on Apple simulators. Also JDK 17+, the Android SDK with
its command-line tools, and [xcodegen](https://github.com/yonaskolb/XcodeGen)
(`brew install xcodegen`).

`make help` lists everything. The usual loop:

```bash
make test           # shared tests, on this host's simulators and the JVM
make wear-avd       # once: install the Wear system image, create the AVD
make wear-emulator  # boot it (blocks, so give it its own terminal)
make wear-run       # build, install, launch on the watch
make watch-build    # regenerate the Xcode project and build for the watch simulator
make test-watch     # watch unit and UI tests on the watch simulator
make phone-build    # the iPhone app, with the watch app inside it
make test-phone     # iPhone app UI tests on an iPhone simulator
make pair-check     # iPhone -> watch over WatchConnectivity, on paired simulators
make wear-pair-check # phone <-> watch over the Data Layer, on paired emulators (see below)
make test-device    # Wear, shared and phone app tests on a watch or emulator
```

The Android phone app has no install target: `./gradlew :androidApp:installDebug` puts it on a
connected phone or emulator.

Targets that depend on the host architecture (which Kotlin/Native target the tests run on,
which arch xcodebuild gets, which emulator images are installed) are derived from `uname -m`, so
the same commands work unchanged on Apple Silicon and on Intel Macs.

The watch and iPhone apps build `sharedLogic` themselves: a pre-build script picks the Kotlin
target for the SDK and architecture being built, links it, and stages it where
`FRAMEWORK_SEARCH_PATHS` expects it.
Nothing to run by hand. Building from Xcode.app may need `JAVA_HOME` set, since Xcode does not
inherit a shell profile.

The Apple targets need simulator runtimes matching Xcode's SDKs. Without them every
`xcodebuild` invocation fails with "Found no destinations":

```bash
xcodebuild -downloadPlatform watchOS
xcodebuild -downloadPlatform iOS
```

Simulator builds are signed ad-hoc rather than with signing disabled. Disabling it strips
entitlements, and with no keychain access group every settings save fails silently with
`errSecMissingEntitlement`: the app appears to finish setup and reopens unconfigured.

### On Intel Macs

The Apple side builds and tests on an Intel Mac, but Kotlin/Native has deprecated the `macos_x64`
host and the `watchosX64` target, so a later Kotlin release can remove them. Wear OS is
unaffected. CI builds and tests the Apple side on Apple Silicon runners.

## Escalation

A breach runs every configured channel through `Escalator`. The platform's own channel is
always registered and a user-supplied one is **added, never substituted**: a mistyped webhook
should cost a redundant alert, not the alarm. A channel that throws is recorded as a failure
and the rest still run.

A failed send is retried up to five more times, waiting 30 seconds and doubling each time, and
only for what is still owed: a channel that got through is not run again, and contacts already
texted are not texted twice. One channel or one contact getting through does not end the
retries for the rest. On Wear OS the retries run in a background worker that outlives the app.
On Apple Watch they run inside the app, and watchOS does not let a suspended app wake itself,
so a retry waits until the app runs again.

| Platform | Built-in channel | Why |
| --- | --- | --- |
| Wear OS | SMS to every contact, no tap: from the watch's own radio, or through the phone | `SEND_SMS` under Play's *Physical safety/emergency alerts* exception |
| Apple Watch | Calls the first contact, once the wearer taps Call on watchOS's own prompt | watchOS ships no `MessageUI`, so it **cannot** text at all, and it asks the wearer to confirm every call an app starts |

Most Wear OS watches have no cellular radio, and an LTE one without an active line, or without
the SMS permission, cannot text either. Such a watch hands the breach to its phone over the Data
Layer, and the phone texts the contacts from its own radio. That works whenever the phone is in
Bluetooth range, or both are online, because the Data Layer also relays through Google's
servers. A handover that arrives late is still texted, with the time the alert was raised added.
The phone then reports back, so the watch's alert screen and its last-alert record say whether
the contacts were texted, rather than only that the phone has the breach. A disarm that races
the alarm recalls a handover the phone has not texted yet. The recall replaces the breach in the
Data Layer, so a phone that was out of reach never receives the breach at all. No recall is sent
while an earlier handover is still waiting on the phone, because replacing that one would lose
its alert.
The watch's settings say which way a breach will go, or warn when it can reach no one: no
contacts, or a watch that cannot text with a phone not allowed to.

The Apple Watch asymmetry is not an oversight. `MFMessageComposeViewController` is iOS-only, and
even there it needs a human to tap Send, which is useless at the moment someone cannot act.
Dialing is the only alarm watchOS raises without a server, and it has the same flaw: watchOS
asks the wearer to tap Call first, and it reaches one person. That is why configuring a
bring-your-own channel matters much more on Apple Watch.

**Bring your own** (`HttpEscalationChannel`) takes either an HTTPS webhook or Twilio
credentials. Twilio texts every contact; a webhook receives the breach and the contact list, and
reaching them is up to the server behind it. Unconfigured, it reports `NotConfigured`, which is
treated as a non-event rather than a failure, unless the saved settings could not be read: a
storage fault that hides the contacts or the channel is a failure, and is retried. It is written against a small `HttpPoster`
interface over each platform's own HTTP client, so `:sharedLogic` needs no HTTP library. Its
only dependencies are kotlinx-coroutines and, on Apple, kmpeer, which is worth something in an
app asked to carry an emergency path.

> **On Apple Watch it is set in the iPhone app.** Typing an HTTPS URL or a Twilio token on a
> watch is not reasonable, so the iPhone app has one screen for exactly this, sends it over
> WatchConnectivity, and the watch writes it into the same Keychain the breach path reads; the
> watch's settings show which channel it holds. WatchConnectivity only reports a send accepted,
> so the watch confirms each channel back, and the iPhone shows "On your Apple Watch" once it
> has. Without it (no iPhone, or never set up), an Apple Watch breach dials one person and that
> is all, reported `Unconfirmed` because `openSystemURL` reports nothing back. On Wear OS the
> phone companion sets it, and it reaches everyone alongside the SMS. The iPhone's channel
> reaches the watch between paired simulators (`make pair-check`) and between a real iPhone and
> Apple Watch; a breach posting to it has not yet been checked on real hardware. See
> [Open decisions](#open-decisions).

### What the contacts are told

The built-in wording is deliberately clinical and says only what happened: the code was wrong,
or no code came in time, or the duress code was used. That is the right default and the wrong
only option, so the message is yours to write. The useful parts are the ones the app cannot
know: who to call first, which way the walk home goes, what name the reader will recognize.

Written on the phone, where there is a keyboard, and pushed to Wear OS along with the contacts.
Apple Watch edits its own copy in its settings screen; its iPhone app deliberately does not
touch it, so the watch stays its only writer.
Leave it empty and the built-in wording is used, which also means improving that default still
reaches everyone who never wrote their own. Your own text is capped at 280 characters, which
fits in two SMS parts unless it uses emoji or letters outside the basic SMS alphabet, which need
more. A duress alert adds its warning, and with it a third part. Phones join the parts back into
one message.

**A duress breach always carries its warning, whatever you wrote.** "They are being forced to
disarm and cannot speak freely" is not a description of the alarm, it is an instruction to the
person reading it, and they cannot infer it. It is appended rather than substituted, and both
editors preview the finished text for every reason before it can be saved.

### Getting to it quickly

An app nobody can open in time is not a safety app. Both watches have a way in from the face
itself: a tile on Wear OS, one swipe across, and a WidgetKit complication on Apple Watch,
one tap. Tapping either opens the hold screen.

**Neither shows whether the watch is armed, on purpose.** It would be the most useful thing on
that screen and the most dangerous. Neither surface decides when it is redrawn: the system does,
and WidgetKit budgets it outright. So the only thing either could honestly promise is that its
text was true at some point, and a face still reading ON WATCH over a session that ended twenty
minutes ago is a lie exactly where somebody would rely on it, with nothing to tell them. The app
itself is the only honest answer to "am I covered", so both surfaces exist to reach it rather
than to replace it. The Wear tile's wording is asserted in a test for that reason.

This also removes a reason to leave the app sitting open, which on Wear OS means
`FLAG_KEEP_SCREEN_ON` draining the battery for the length of a walk, on an app whose documented
failure is that a dead watch sends nothing.

## Setup

There is **no default PIN**. A fresh install is unconfigured, and the watch routes to its setup
flow instead of arming: a compiled-in fallback is exactly the thing that ends up shipping.

- **On the watch**, first run asks for a PIN twice, since a PIN mistyped once during setup is
  one the user cannot enter under pressure later. It then offers the optional duress code, which
  Settings can also add, change or remove later, under Security. Security asks for the current
  PIN first, so someone holding the unlocked watch cannot swap in codes of their own before the
  next walk.
- **On an Android phone** (`androidApp`), for Wear OS: choose emergency contacts, write the
  alert message, and set an optional alert channel. Wear OS has no contact picker and no
  sensible way to type a sentence. The app uses the system picker rather than `READ_CONTACTS`,
  so it never holds a permission over the whole address book. It also asks to send texts, for a
  watch that cannot send its own.
- **For Apple Watch**, contacts are chosen on the watch itself, from the Contacts it is allowed
  to read, and the alert message is written there too. The iPhone app (`iosApp`) sets only the
  alert channel.

**Neither code is synced.** The watch checks the PIN and the duress code, and no other device
has any use for either, so neither leaves the watch it was set on. A duress code sent from the
phone would give one field two writers with no way to order them, and the watch would always
lose: every phone push rewrites the settings from the phone's copy, so a duress code set on the
watch would be deleted the next time the user added a contact. Each watch owns both codes
outright, and the iPhone app never touches either.

Settings are stored through `SettingsStore`. On Android every value is encrypted with
AES-GCM under a non-exportable Android Keystore key, so the PIN and contacts are ciphertext at
rest, and each value is bound to the slot it belongs in so the ciphertexts cannot be swapped
for one another. Clearing app data destroys the key and returns the app to unconfigured, which
is the right failure: better to re-run setup than to arm with a PIN nobody remembers setting. On
Apple Watch, settings are Keychain items that never leave the watch
(`kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly`), encrypted by the system Keychain rather
than by the app.

## Open decisions

Several of these can only be settled on a real watch. Those questions are collected, with steps
and the claim each answer would change, in
[docs/hardware-test-plan.md](docs/hardware-test-plan.md).

- **Both syncs have been exercised on paired hardware.** A webhook saved in the iPhone app
  reached a real Apple Watch whose app was closed, as soon as the app opened, and the watch's
  confirmation came back to the iPhone (hardware test plan, A13). Contacts and an alert message
  set on an Android phone reached a Pixel Watch 5 within a second, and a change made while the
  watch was unreachable arrived about 7 seconds after it reconnected (W5). Both have also been
  exercised between paired emulators and simulators. `make wear-pair-check` sends
  settings from a phone emulator over the real Data Layer to a Wear emulator whose app is
  closed, then sends again while the watch is unreachable and confirms the change arrives once
  it is back. `make pair-check` sends the iPhone's channel to a paired watch simulator, where it
  is applied and survives a relaunch. On Wear OS a watch with its own internet connection also
  gets the settings through Google's cloud relay when it is away from the phone, and airplane
  mode on the watch leaves Bluetooth to the phone on, so a watch is truly unreachable only in
  airplane mode with the phone's Bluetooth off.

  The emulator pair takes one setup: `make wear-avd` and `make android-avd`, boot both with
  `make wear-emulator` and `make android-emulator`, sign in to the Play Store on the phone and
  install the Google Pixel Watch app, then `make wear-pair` and answer its prompts. The pairing
  lasts; after a restart `make wear-pair` only reconnects it. With both running, set
  `ANDROID_SERIAL` for targets that talk to one device, such as `make wear-run`.
- **Wear OS cannot edit the alert message on the watch.** It is prose, and there is no
  sensible way to type a sentence on a watch, so the phone writes it and the watch shows it
  read-only, exactly as with contacts. Apple Watch edits its own, and its iPhone app leaves it
  alone. A Wear OS user with no phone to hand gets the built-in wording.
- **A duress breach on Apple Watch is discreet only with an alert channel.** With a channel
  set, a duress breach skips the call to the first contact and reaches everyone through the
  channel. Without one, the call is the only way to reach anyone, so it still dials, and the
  call appears on the watch in front of whoever is forcing the disarm; the watch's settings warn
  about this. On Wear OS a duress breach sends its texts with nothing on screen.
- **An Apple Watch without the iPhone app reaches one contact.** The bring-your-own channel is
  set only from the iPhone app, so a watch-only user, which the app still supports, gets the
  built-in path alone: one call, unconfirmed. The watch's settings say so in orange rather
  than leaving it to be discovered. This matters more than it would on Wear OS, where SMS
  reaches everybody without a channel.
- **Apple Watch durability is partial and cannot be made equal to Wear OS.** A scheduled
  extended runtime session relaunches the app at the deadline, but only for users who make
  Halotap their default responder for that session type; a local notification covers the
  rest, and can only buzz rather than send. A breach is guaranteed to be *noticed* on Apple
  Watch, not *sent*; see [SECURITY.md](SECURITY.md). The notification asks the wearer to open
  Halotap to send the alert, and opening it more than two minutes after the deadline sends
  nothing: the app only reports that a breach was missed.
  Noticed only if notifications are allowed, which Settings shows, and possibly not through a
  Focus, which nothing measures yet: `.timeSensitive` would get past one but needs an
  entitlement a free Apple ID may not be able to sign.

  Two parts of that paragraph are measured and one is not. On the simulator a session
  scheduled 90 seconds out fired at 90 seconds, and the SDK's own limit is 36 hours
  (`ScheduledTooFarInAdvance`), so scheduling and firing are real. **Relaunching a dead app is
  unverified.** Terminating the app with a session due ten seconds later did not bring it back
  inside a minute, but a test harness terminating an app is a force-quit, which Apple documents
  as suppressing background relaunch anyway, so that proves little. The open question is
  narrower than the paragraph above suggests: does a scheduled `alarm` session relaunch an app
  the *system* evicted, as opposed to one the user killed? That needs a wrist.

  Also unverified, and pulling the other way: `requestAutoLaunchAuthorizationStatus` returns
  `UnsupportedSessionType` for the `alarm` type, which would mean the default-responder
  condition above does not apply to this app at all, and that
  `BreachScheduler.scheduledSessionsAvailable` can never return true. Nothing calls it, so
  nothing depends on the answer.
- **The UI tests cover only part of the app.** Both watches drive their real screens in UI
  tests: setup, arming, the challenge, duress, the alert and the way back out. An interrupted
  hold is UI-tested on Wear OS only; on Apple Watch only the shared rules for it are tested.
  Wear OS's settings screen is tested for what a breach will do, the PIN gate to Security, its
  decoy, its wait and the way back. The Apple Watch's settings are tested for changing the PIN
  and for Security's decoy; its editors for contacts and the alert message have no UI tests.
  The Android phone app's setup screen is tested for its warning, contacts, message
  preview, alert channel and texting permission, and the iPhone app's channel screen for
  refusing an invalid channel and keeping a saved one. The message's own rules are covered in
  `:sharedLogic`.
- **The secret is encrypted, not hashed.** Hashing would be stronger, but needs a real KDF, and
  hand-rolling one is worse than hardware-backed encryption at rest.
- **Launching fast is done; a Wear OS watch-face complication is not.** Wear OS has a tile one
  swipe from the face, and Apple Watch a WidgetKit complication one tap from it. What is still
  missing is a Wear OS *complication*, which would be one tap there too. The tile is a swipe
  plus a tap, and the gap is small enough that it has not been worth a second surface.
- **An expected-return timer, for activities where a finger cannot stay on the screen.**
  Hold-to-arm works because the alarm fires when the user *stops* affirming, which covers being
  grabbed, dropping the watch, or going unconscious with no presence of mind required. Running
  breaks that: arms swing, so the only thing left is a panic button, and a panic button asks for
  five successful actions at the worst possible moment. "Back in 40 minutes" keeps the dead-man
  property with no interaction during the activity at all: come back and disarm, or the alarm
  goes out.

  Most of it is already built. The expiry simply *is* the release, so it opens the same
  challenge and runs the same escalation path, and a long deadline is only correct because the
  clock already counts time the watch spent asleep. What is left: the armed marker has to persist
  an until-time on both platforms, and Wear OS needs a second alarm kind, which means its own
  request code because `BreachAlarms` deliberately uses a constant one so `cancel` addresses
  what `schedule` set. It also needs exact alarms, which the ten-second deadline does not: a
  fresh install on API 34 is refused them, and the inexact fallback is only on time because
  AlarmManager leaves an alarm under ten seconds out unfuzzed. A forty-minute one would not be.

  Four decisions already reasoned through, recorded so they are not re-litigated:
  - **One session at T plus grace, one notification at T.** Not two scheduling stages.
    `MustBeActiveToStartOrSchedule` means the app must be foreground-active to schedule, and at
    T a woken app may not be, so it could not arrange its own second stage. Notifications fire
    with the app dead, so the buzz at T does not depend on any of this.
  - **The grace at expiry must not be ten seconds.** That number is right for someone standing
    still with a finger on the screen, not for someone whose watch is on a charger across the
    room. A minute or two, which is the job `HalotapSettings.graceMillis` was declared for;
    nothing reads it.
  - **Presets, not a dial.** Four taps beats a crown-driven picker on that screen in the dark,
    and nobody needs 37 minutes.
  - **Extending must cost the PIN.** A "+15 min" action on the T notification is the obvious
    kindness and it is a suppression hole: anyone holding the watch could extend forever and the
    alarm would never fire. The wearer enters the PIN and re-arms.

  The platform asymmetry is the thing to go in with open eyes. On Wear OS this is a real
  unattended alarm. On Apple Watch the app will certainly have been evicted forty minutes in, so
  the feature is only as good as the relaunch question in the durability note above; until that
  is answered on hardware, assume it buzzes at T and sends nothing by itself.
- **Telling the contacts it is over.** The alert screen can be stood down with the disarm
  PIN, but that only clears the watch. Nobody has told the people who were texted, and doing
  that is the same delivery problem as sending the alert in the first place.
- **Both watches tap the wrist during a hold; only Apple Watch buzzes at the deadline.** Each
  taps every two seconds while a hold is armed and the finger is down, so the wearer can tell
  without looking that a touch armed it, and taps twice for a wrong PIN. Apple Watch also tries
  to buzz once when watchOS breaks a hold, which is not yet confirmed to play. The right PIN and
  the duress code get no tap, so they still look the same. Wear OS vibrates for nothing else, so
  a breach there is silent and only visible. Apple Watch also taps the wrist whenever the
  deadline arrives, foreground or background, because watchOS treats a scheduled extended
  runtime session that played no alarm as a misbehaving app and offers to disable the app's
  background tasks, which would take the durability with it. So that haptic is a platform
  requirement rather than a product decision, and copying it to Wear OS for symmetry would be
  copying someone else's workaround. **If a Wear breach haptic is ever added, a duress breach
  must stay silent.** A buzz is as observable as a pixel: if duress taps the wrist and an
  ordinary disarm does not, an onlooker who sees it twice has learned the tell. The duress UI
  test compares rendered trees and cannot see this.
- **The alert screen does not survive a force-quit.** Killing the app returns it to standby
  with the red screen gone, and no in-app gate can prevent that. The *delay* is not
  skippable with it: the wrong-code count and its doubling wait are persisted, so relaunching
  does not hand back a fresh set of attempts. Clearing the screen is cosmetic either way.
  This is why the alert record exists and why it is the part that is actually defended.

## Releasing

The version is declared once, as `appVersion` in `gradle/libs.versions.toml`. Everything else
derives from it: the Android `versionName`, both `versionCode`s, and the Apple
`MARKETING_VERSION` and `CURRENT_PROJECT_VERSION`.

```
appVersion = "v0.2.4"
  -> versionName    0.2.4      (the "v" is stripped; Apple rejects it)
  -> versionCode    2040       phone
  -> versionCode    2041       wear, +1 so Play sees two distinct APKs
  -> build number   2040       iPhone, watch and complication
```

Patch versions are spaced ten apart (`0.2.4` is 2040, not 204), so the wear `+1` can never land
on the next patch's phone code. Under the spacing before 0.2.1 it did: wear 0.2.0 and phone 0.2.1
were both 201, which Play rejects as a duplicate versionCode for one `applicationId`. A
TestFlight upload takes the next number after the latest TestFlight build when that is higher.

To release: bump `appVersion`, add a matching `## [0.2.4]` section to
[CHANGELOG.md](CHANGELOG.md), and push a matching tag (`v0.2.4`). The release workflow refuses a
tag that disagrees with the catalog, or one with no changelog section. Both are cheap to catch
before a build reaches a store and impossible to fix afterwards.

Publishing stops at **Play internal (draft)** and **TestFlight**, never straight to production.
A safety app that auto-promoted itself on a tag push is one bad release away from leaving people
without a working alarm, so the final promotion stays a deliberate click.

Both publish steps are skipped, with a notice, when their credentials are absent, so tagging is
useful before either store listing exists. Without the keystore secrets the APKs are not signed
or attached to the release either. To enable them, set:

| Secret | For |
| --- | --- |
| `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD` | Signing the Android APKs and bundles |
| `PLAY_SERVICE_ACCOUNT_JSON` | Uploading to Play |
| `APPLE_TEAM_ID`, `APP_STORE_CONNECT_KEY_ID`, `APP_STORE_CONNECT_ISSUER_ID`, `APP_STORE_CONNECT_KEY_P8` (base64 of the `.p8`) | Registering app IDs, creating profiles and uploading the iPhone build, watch app inside |
| `APPLE_DIST_CERT_P12_BASE64`, `APPLE_DIST_CERT_PASSWORD` | The Apple Distribution certificate the builds are signed with |

The first release of each still needs its listing created by hand: Play will not accept an
upload for an app that does not exist, and App Store Connect needs the record before a build
can be attached.

### Android APKs

Each GitHub release made with the signing secrets carries two signed APKs,
`halotap-phone-<version>.apk` for the phone and `halotap-wear-<version>.apk` for the watch, so
Android builds install without Play. The phone one opens like any downloaded APK; the watch has
no browser, so the wear one goes on over `adb install` with the watch's wireless debugging on.
The bundles Play needs stay attached to the workflow run instead, since a bundle installs
nowhere else.

Android installs an update only when it is signed by the same key as the installed app. The
release workflow therefore pins that key's certificate digest, and a release signed by any
other key fails rather than reaching users who could then never update. Losing the keystore
has the same effect, so it lives outside this repository and needs a copy somewhere other than
the Mac that made it.

### TestFlight

`bundle exec fastlane ios beta` (or `make testflight`) builds the iPhone app with the watch app
inside it and uploads it to TestFlight. It never submits anything for review, App Store or Beta
App Review, so builds reach internal testers only. An internal group with automatic distribution
gets every build by itself; `groups:"Name"` is for groups without it. A tag push already
uploads to TestFlight; the **TestFlight** workflow in GitHub Actions does the same on demand,
using the secrets above, for builds between tags. To run the lane locally, copy
`fastlane/.env.example` to `fastlane/.env` and run `bundle install`, which needs Ruby and
Bundler.

App Store Connect only accepts builds from **Xcode 26 or later**, which needs macOS 15.6 or
later on the Mac that builds it; the lane stops early on an older Xcode.

Builds are signed with one Apple Distribution certificate, kept as the `APPLE_DIST_CERT_*`
secrets and, for local runs, in the login keychain. Through the API key, which needs the
**Admin** role, the lane registers the three app IDs and creates their App Store profiles, so
there are no profiles to manage. `fastlane ios beta dry_run:true` signs and exports without
uploading, on any Xcode, though it still needs the API key and the certificate.

## Contributing and security

[CONTRIBUTING.md](CONTRIBUTING.md) covers the build, the tests, and the handful of things that
have bitten us. [SECURITY.md](SECURITY.md) has the threat model and how to report a
vulnerability privately. Please do not open a public issue for anything that defeats the alarm.
[PRIVACY.md](PRIVACY.md) describes what is stored and what leaves the device. Everyone is
expected to follow the [Code of Conduct](CODE_OF_CONDUCT.md).

## License

[Apache 2.0](LICENSE). Free and open source.
