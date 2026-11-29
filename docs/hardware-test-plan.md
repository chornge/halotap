# Hardware test plan

Every question in this repo that only a real watch can answer, in one place. Each test says why
it matters, how to run it, what to write down, and **which written claim the result changes**,
because a measurement that does not get folded back into the README is one that gets
rediscovered.

Ordered by what the answer unblocks, not by how long it takes. A1 and W1 are the two that decide
whether each platform's central promise is real.

Some tests need a small Debug-only hook that does not exist yet. They are marked **Needs:** and
are worth building before the hardware arrives, so the first evening is spent measuring.

## Before the first run

### Apple Watch

- **It pairs only with an iPhone**, and needs watchOS 11 or later (the deployment target).
- **Developer Mode** has to be turned on on the watch before Xcode will install to it.
- **Signing.** The project names no team. Choose one for `HalotapPhone`, `Halotap` and
  `HalotapComplication` under Signing & Capabilities. `make watch-project` regenerates the
  project from `project.yml` and drops that choice, so either choose again after each
  regeneration or pass `DEVELOPMENT_TEAM=<id>` to `xcodebuild`.
- **A free Apple ID works, and expires after 7 days.** After that the app does not open at all.
  For most apps that is an inconvenience. For this one it means a watch that looks protected and
  cannot even launch, so do not rely on a free-provisioned build for a real walk, and re-run from
  Xcode to renew it.
- **Run the Debug configuration.** The clock probe (A7) only exists there.
- **Write down:** model, watchOS version, cellular or not, free or paid Apple ID.

### Wear OS

- **It pairs only with an Android phone**, and the phone is not optional here: contacts, the
  alert message and the bring-your-own endpoint are all written on the phone (`androidApp`) and
  synced. A watch with no phone has nobody to alert, and says so in its settings.
- **ADB.** Turn on developer options and wireless debugging on the watch, then pair with
  `adb pair`. Shut the emulator down first: `./gradlew installDebug` installs on every connected
  device, and `make wear-run` addresses a single one.
- **Write down:** model, Wear OS version and API level, LTE or not, and whether a line is active.

## Apple Watch

### A1. Does a breach with the wrist down actually reach anyone?

The scenario the whole Apple Watch promise is about, and the one the simulator cannot do,
because a simulator never suspends.

**Changes:** README, "Apple Watch durability is partial"; SECURITY.md, "noticed, not sent".

1. Add a contact whose phone you can watch (a second phone, or a friend who knows the test).
2. Confirm Settings shows Notifications **On**.
3. Arm, release, and lower your wrist immediately. Do not touch the watch for 60 seconds.
4. Raise your wrist. Do not tap anything yet.

**Write down:** whether the wrist was tapped, and at about what time after release; what was on
screen when you raised it; whether a call was placed, and when; and what Settings, Last alert
says. Then repeat with step 3 replaced by pressing the crown to leave the app before lowering
your wrist, which is the "app not on screen" case.

### A2. Does a Focus hold back the breach notification?

A runner at dusk may well have a Fitness or Do Not Disturb Focus on. The notification is sent at
the default interruption level, which a Focus is allowed to hold back.

**Changes:** README, durability; SECURITY.md, the Apple Watch durability entry.

1. Turn on Do Not Disturb.
2. Run the second variant of A1 (leave the app, then lower your wrist).

**Write down:** whether the wrist was tapped. If it was not, run A3.

### A3. Can `.timeSensitive` fix A2, and can a free Apple ID sign it?

`interruptionLevel = .timeSensitive` exists to get through a Focus, but it needs the
`com.apple.developer.usernotifications.time-sensitive` entitlement. Whether a free Apple ID can
sign that is unclear, and so is what happens to a time-sensitive notification sent *without*
the entitlement. One report has it not appearing at all, which is why it is not in the code yet.

**Changes:** whether `BreachScheduler.scheduleNotification` sets the level, and the entitlements
file.

1. Without the entitlement, set `content.interruptionLevel = .timeSensitive` and run A1's
   second variant with no Focus on. **Write down:** did the notification arrive at all?
2. Add the entitlement to `watchApp/Halotap.entitlements` and build. **Write down:** did signing
   succeed with your account type?
3. If it signed, repeat A2. **Write down:** did it get through the Focus?

### A4. Refused notifications, and where the switch lives

Settings now says so when notifications are refused, and tells the user to "turn them on in
notification settings". That wording is deliberately vague, because where a watch-only app's
switch lives (the watch's own Settings, or the Watch app on the iPhone) was not checkable on the
simulator.

**Changes:** the text under Notifications in `SettingsView`.

1. Delete the app, reinstall, and answer **Don't Allow** at the end of setup.
2. Open Settings. Expect Notifications to read **Off** in red.
3. Find the switch. **Write down:** the exact path.
4. Turn it on and come back to the app without relaunching it. Expect **On**.

### A5. Does a scheduled session relaunch an app the system evicted?

**Needs:** a Debug button that schedules a session a chosen number of minutes ahead. The spike
that measured on-time firing used one, and it is not in the tree.

The simulator showed sessions firing on time while the app was alive. It could not show a
relaunch from dead, because a harness terminating an app is a force-quit, and Apple documents
force-quitting as suppressing relaunch anyway. This answer gates the expected-return timer: if
it is no, that feature on Apple Watch only ever buzzes.

**Changes:** README, "Relaunching a dead app is unverified", and the expected-return timer's
platform asymmetry paragraph.

1. Schedule a session 20 minutes out.
2. Use the watch normally for those 20 minutes: open several other apps, let it sleep. **Do
   not** force-quit Halotap.

**Write down:** whether Halotap came back on its own at the deadline.

### A6. What does `requestAutoLaunchAuthorizationStatus` really say?

**Needs:** a Debug readout of the status and error. `scheduledSessionsAvailable` is dead code,
so nothing shows it today.

On the simulator it returns `UnsupportedSessionType` for the `alarm` type, which would mean the
"default responder" condition the docs describe does not apply to this app at all.

**Changes:** README, the `UnsupportedSessionType` paragraph; `scheduledSessionsAvailable`, which
either becomes useful or gets deleted.

**Write down:** the status and the error, exactly.

### A7. Does the app clock keep counting while the watch sleeps?

The procedure, and how to read the result, are in
[clock-measurement.md](clock-measurement.md). One idle reading and one with a live challenge
close it out.

**Changes:** SECURITY.md, "Letting the watch sleep no longer extends the deadline"; the status
line of `clock-measurement.md`.

### A8. Does the dial actually go through?

watchOS cannot text, so the built-in channel dials the first contact, and `openSystemURL`
reports nothing back. That is why the alert record says "delivery unconfirmed".

**Changes:** README, the channel table; SECURITY.md, "An Apple Watch breach reaches one
contact".

1. Trigger a breach with the iPhone nearby. **Write down:** was the call placed, and what did
   the alert record say?
2. Cellular models only: repeat with the iPhone switched off.
3. Start a real call on the watch, then trigger a breach. Expect the existing call not to be cut
   off. **Write down:** what happened to both calls.

### A9. The complication on a real face

**Changes:** CHANGELOG and README, "Getting to it quickly", if anything misbehaves.

For each family the face offers (circular, corner, rectangular, inline): add it, tap it, and
confirm the hold screen opens. **Write down:** seconds from raising the wrist to ON WATCH.

### A10. An incoming call mid-hold

**Changes:** README, "An interruption is not a release".

Hold, and have someone call you. Let it ring out, or answer and hang up. **Expect:** ON WATCH
when you return, and no challenge started behind the call.

### A11. Duress, felt rather than drawn

The UI tests prove a duress code is *drawn* exactly like a real disarm. They cannot feel the
wrist.

**Changes:** README, the duress paragraphs, if anything differs.

Do several real disarms and several duress disarms, eyes closed for some of them. **Write
down:** anything that differs between the two, in buzz, timing or the return to idle.

### A12. Battery over a long hold

Hold for 30 minutes. **Write down:** battery before and after.

### A13. The iPhone's channel reaching a real watch

`make pair-check` proves it between paired simulators. This is the same check across a real
Bluetooth link, and the only way to learn how long delivery takes when nobody is waiting on it.

**Changes:** README ("Neither sync transport has been exercised on paired hardware"),
SECURITY.md, kmpeer/README.md "Status".

1. Install `HalotapPhone` on the iPhone; the watch app comes with it. Set a webhook pointing at
   a request bin you can watch. **Expect:** the watch's Settings shows "Webhook to <host>".
   **Write down:** how long after saving it appeared, with the watch app open and with it closed.
2. Breach on purpose. **Expect:** the request bin receives the POST alongside the call.
3. With the watch app closed and the watch on the charger, change the channel to Twilio on the
   iPhone. Open the watch app an hour later. **Write down:** whether Settings already shows
   Twilio, or only after a few seconds.
4. Uninstall the iPhone app only. **Expect:** the watch app still opens, arms and breaches.

## Wear OS

### W1. Is the breach alarm on time without exact-alarm permission?

Run this first. From API 34 `SCHEDULE_EXACT_ALARM` is not granted to a fresh install, and
nothing in the app requests or reports it, so on a new Wear OS 5 watch the breach alarm is
`BreachAlarms`' inexact fallback. On an API 34 emulator that was measured as harmless: the
fallback got a zero window, because AlarmManager does not fuzz an inexact alarm less than ten
seconds out, and fired at 11.3s awake and 10.5s in forced Doze. What the emulator cannot show is
a manufacturer's own power management, which is where real watches differ.

**Changes:** README, the Wear OS durability claims; the comment in `BreachAlarms`. If it is late,
this becomes a fix of the same shape as the notification ones.

1. Install fresh, then `adb shell dumpsys package com.halotap.app | grep SCHEDULE_EXACT_ALARM`.
   **Write down:** whether it says `granted=false`.
2. Arm, release, press the side button to leave the app, and cover the screen with your palm.
   **Write down:** how long after release the SMS (or the alert record) appears.

### W2. SMS on a real radio

LTE watch with an active line only.

**Changes:** README, the channel table.

1. One contact, built-in message. **Write down:** delivered, and the alert record text.
2. Several contacts, and a custom message close to 280 characters, sent with the duress code so
   the warning is appended. **Write down:** did every recipient get it, and as one message or
   several?

### W3. SMS with no radio

Most watches have none, so the breach is handed to the phone, which texts. `make
wear-pair-check` shows the handover between emulators; this checks it with a real phone's radio.

**Changes:** README, the channel table and the paragraph under it.

1. Allow texting in the phone app. Confirm the watch's settings say "through your phone".
2. Trigger a breach with the phone nearby. **Write down:** whether every contact got the text,
   from the phone's number, and how long after.
3. Phone in airplane mode, trigger another, then turn the phone's radio back on.
   **Write down:** whether it was texted late, and with the time it was raised.
4. **Write down:** what the alert screen said before and after the phone texted, in both
   steps. It must read "Handed to your phone to text" until the phone has texted, then
   "Contacts alerted", or "Could not reach contacts" if the phone could not send.

### W4. Notification permission and the boot notice

**Changes:** the CHANGELOG entry for the Wear notification fix, if it does not hold.

1. Fresh install on Wear OS 4 or later. Expect both permission prompts together at first launch.
   Allow both.
2. Arm, and while holding, power the watch off with the side button. Power it on.
   **Expect:** "Halotap stopped watching". **Write down:** whether it appeared, and how long
   after boot.

### W5. Sync between a real phone and a real watch

`make wear-pair-check` runs both steps between paired emulators, and they pass: settings reach
a closed watch app within seconds, and a change made while the watch is unreachable arrives
seconds after it reconnects. This checks the same over a real Bluetooth link.

A watch with its own Wi-Fi or LTE still gets Data Layer items through Google's cloud relay when
it is away from the phone, which the emulators showed: with only their direct link cut, the
change arrived anyway. So step 2 needs airplane mode, and a delivery while the watch is merely
out of Bluetooth range is expected, not a failure.

**Changes:** README and SECURITY.md, "has not been exercised on paired hardware".

1. On the phone, add contacts, write a message and set an endpoint. Confirm each arrives in the
   watch's settings.
2. Put the watch in airplane mode, change all three on the phone, then reconnect.
   **Write down:** whether and when the changes arrived.

### W6. Doze and battery saver

**Changes:** README, Wear OS durability.

Arm, release, leave the app and cover the screen. Repeat with Battery Saver on. **Write down:**
how late the alert went out each time.

### W7. The tile in the real carousel

Add the tile, tap it, and confirm the hold screen opens. **Write down:** seconds from the watch
face to ON WATCH.

### W8. An incoming call mid-hold

Same as A10: expect ON WATCH afterwards and no challenge behind the call.

### W9. Battery over a long hold

The hold keeps the screen on (`FLAG_KEEP_SCREEN_ON`). Hold for 30 minutes. **Write down:**
battery before and after, and whether the low-battery warning appears below 15%.

### W10. Duress, felt rather than drawn

The Wear app never vibrates, so expect nothing on either path. **Write down:** anything that
differs.

## Recording results

Add a `## Results` section at the end of this file: the date, the device and OS version, the
test id and what happened. Then change the claim the test names, in the same commit, so the
README never says something a result has already contradicted.
