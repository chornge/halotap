# Security

Halotap is a personal-safety app. A security bug here is not an inconvenience: it is
somebody's alarm not going off. Please report anything you find.

## Reporting

Use GitHub's [private vulnerability reporting](https://github.com/chornge/halotap/security/advisories/new)
so the report is not public while it is being fixed. If that is unavailable, email
christianmbaba@live.com with `HALOTAP SECURITY` in the subject.

Please include what you did, what happened, and the device and OS version. A proof of concept
helps enormously. You will get an acknowledgement within a few days; this is a volunteer
project, so please be patient beyond that.

Do not open a public issue for anything that would let someone defeat the alarm on a device
they are holding.

## What Halotap is trying to protect against

Someone who takes the watch, or who is standing next to the user forcing them to disarm it.
The app assumes the attacker is physically present and may be able to see the screen.

In scope, and worth reporting:

- Anything that lets a breach be suppressed without the correct code
- Anything that erases or forges the stored record of an alert that was sent
- Anything that distinguishes a duress entry from a real disarm, from the outside: a
  different screen, a different delay, a different counter, a buzz on one and not the other.
  The list is open on purpose: the test for this compares what the two draw, so anything the
  watch does through a channel other than its screen is outside what that test can see
- Reading the stored PIN, duress code, or emergency contacts off the device
- Escalation failing to send when it should, or sending twice
- The deadline being extendable by changing the device clock, or by any other means --
  including letting the watch sleep through it

## What it does not protect against

These are known and documented rather than hidden. Reporting them is welcome, but they are
not surprises:

- **Powering the watch off.** Scheduled alarms do not survive a reboot, so an attacker who
  turns the watch off before the deadline stops the alert. There is no fix for this: nothing
  runs while the device is off. What Halotap does instead on Wear OS is **admit it**: on the
  next boot it tells the user it stopped watching and that no alert was sent. It deliberately
  does not escalate on boot, which could be hours later and would train people to ignore it.
  watchOS tells apps nothing about a boot, so on Apple Watch the first launch after a restart
  only clears the hold and any open breach the previous boot left behind.
- **The battery running out** has the same effect, and is far more likely than an attacker.
  Halotap warns at 15% or below rather than refusing to arm: someone walking to their car at 8%
  needs it more than someone at 80%, and locking them out would be the worse failure.
- **Force-stopping the app** from system settings cancels its alarms. That is Android
  behavior and cannot be overridden.
- **An interrupted hold breaches after five minutes, not ten seconds.** A call, a dialog, the
  side button or a palm over the screen takes the hold away without a release. So does the
  screen dimming, which on Apple Watch happens about 90 seconds into any hold without a new
  touch, and no watchOS API prevents it: a hold longer than that becomes an interrupted hold
  unless the wearer presses again. Treating that as a release would raise a false alarm behind
  every incoming call, so the hold stays on watch on a five-minute deadline instead, handed to
  the system at once. Someone who covers the screen therefore delays the alert by up to five
  minutes; in 0.2.0 to 0.4.2, an interrupted hold had no deadline at all. On Apple Watch the
  deadline has the same limits as any other (see below).
- **A hold the app stops watching breaches after five minutes.** If the app stops while the
  hold is unbroken, from a crash or the system ending it without warning, nothing on screen can
  report a release. So while the hold lasts, the app keeps a five-minute deadline with the
  system and renews it every minute; once the app stops renewing it, the alert goes out when it
  passes. Before 0.4.4, a hold that ended that way had no deadline at all and sent nothing. On
  Apple Watch the lease has the same limits as any other deadline (see below).
- **A failed send is retried, but on Apple Watch only while the app runs.** A channel that
  fails is retried up to five more times, from 30 seconds apart and doubling, and only to what
  is still owed, so nobody is alerted twice. One channel getting through does not end the
  retries of another, nor one contact reached those of the rest. On Wear OS a background worker
  retries, so it outlives the app. watchOS gives a suspended app no way to wake itself, so on
  Apple Watch a retry waits until the app runs again.
- **A storage fault is reported, not read as an empty setup.** If a saved contact or channel
  cannot be decrypted, because of a Keystore or Keychain fault, the breach counts it as a
  failed send and retries, rather than treating it as nothing configured and stopping without
  a word.
- **A watch with no radio depends on its phone.** It hands a breach to the phone to text, so a
  phone that is off, unreachable with neither device online, or not allowed to text means no
  text goes out. The watch's settings say so beforehand rather than leaving it to be found
  out. What crosses is the alert's wording and when it was raised; no phone number travels
  back.
- **The PIN is encrypted at rest, not hashed.** It is sealed with AES-GCM under a
  non-exportable Android Keystore key, so reading it requires executing code as the app, and
  each value is bound to the preference key it is stored under so the ciphertexts cannot be
  swapped for one another. A key-derivation function would be stronger and is open work.
- **A Wear OS watch gets its contacts only from the phone.** The payload, the `DataMap` round
  trip and the watch applying it are covered by tests on a device, and delivery over the real
  Data Layer between paired emulators by `make wear-pair-check`, including to a closed watch app
  and after a disconnect. Between a Galaxy S20+ and a Pixel Watch 5, contacts and the alert
  message arrived within a second, and after a disconnect once the watch reconnected; see
  `docs/hardware-test-plan.md`, W5. A watch that never receives its contacts has nobody to
  alert, and says so on its own settings screen.
- **Clearing the alert screen is cosmetic, and a force-quit does it for free.** Standing down
  needs the disarm PIN, not the duress code, and wrong codes buy a doubling delay, up
  to a minute. The delay is persisted, so killing the app does not hand back a fresh set of
  attempts; a deadline written before a *reboot* is discarded, because it is a monotonic
  reading and honoring it would lock the user out of their own watch, but the failure count
  survives the reboot so the ladder keeps its place. Killing the app still returns it to
  standby with the red screen gone, which no in-app gate can prevent. This is why the alert
  itself is recorded in settings storage with no API to erase it: the screen is not the
  evidence, the record is.
- **Letting the watch sleep does not extend the deadline, but this is unconfirmed on
  hardware.** Before 0.2.0 the Apple Watch measured every deadline on `mach_absolute_time`, which
  stops while a Darwin device is suspended, and a watch suspends seconds after the wrist
  drops, which is exactly what happens when it is taken. The ten-second challenge was ten
  seconds of *awake* time, and a breach whose deadline had long passed was read as still live,
  so the relaunch escalated nothing at all. Since 0.2.0 the Apple Watch reads
  `CLOCK_MONOTONIC_RAW`, which counts sleep, matching what Wear OS always did. The reasoning and
  a host measurement showing `mach_absolute_time` losing 96% of elapsed real time are in
  `docs/clock-measurement.md`; what is outstanding is a reading from a real watch, worn,
  confirming `CLOCK_MONOTONIC_RAW` holds there. The Debug-only clock probe in the app exists to
  produce it.
- **Apple Watch durability is weaker than Wear OS, and cannot be made equal.** There is no
  `AlarmManager` equivalent. Halotap schedules a `WKExtendedRuntimeSession` at the deadline,
  which relaunches the app, but only if the user has made Halotap the default responder for
  its session type; otherwise it fails with `notApprovedToSchedule`. A local notification
  fires regardless, but it cannot run code, so it buzzes the wrist rather than sending the
  alert. On relaunch the app escalates a breach whose deadline passed within the last two
  minutes. Beyond that it says a breach was missed rather than alerting contacts about a
  walk that is over. **So on Apple Watch a breach is guaranteed to be noticed, not sent.**
  That guarantee needs notification permission. Refused at setup, a breach with the app closed
  tells nobody, the user included; Settings says so in red rather than letting it lapse
  silently, which before 0.3.0 it did. A Focus may also hold the notification back, which is
  unmeasured; see `docs/hardware-test-plan.md`.
- **An Apple Watch breach reaches one contact, by dialing.** watchOS cannot send a text at all,
  so the built-in channel places a call to the first contact, and `openSystemURL` reports
  nothing back, so even that is recorded as unconfirmed rather than sent. watchOS also shows its
  own Call/Cancel prompt before the call, which an app cannot skip, so a wearer who cannot tap
  Call is not reached by it. The bring-your-own channel that reaches everybody is set in the
  iPhone app and sent to the watch over WatchConnectivity; a user without the iPhone app, or who
  never sets it, has the single call only, and the watch's settings say so. Wear OS texts every
  contact and runs the user's own channel alongside it. The iPhone-to-watch delivery and the
  watch's confirmation back have worked between a real iPhone and Apple Watch; a breach reaching
  the channel has not yet been checked on real devices (`docs/hardware-test-plan.md`, A13).
- **"Alert sent" means a channel took the alert, not that a contact received it.** A text counts
  as sent once the network accepts it, since Halotap requests no delivery report; Twilio's
  answer means the message was queued, and a webhook's 2xx means the endpoint accepted it.
  Nothing tells Halotap that a contact's phone received the alert.
- **The channel's credentials travel and rest on two devices.** A Twilio auth token or webhook
  URL set on the iPhone is stored in that iPhone's Keychain (this-device-only, after first
  unlock) and sent over WatchConnectivity, which Apple encrypts between paired devices, into
  the watch's Keychain under the same protection. It is never logged on either side. Neither
  code travels: the PIN and duress code stay on the watch that checks them.
- **A duress code on Apple Watch is discreet only with an alert channel.** The call to the first
  contact would appear on the watch in front of whoever is forcing the disarm, so a duress
  breach skips it when an alert channel is set. Without a channel, the call is the only way to
  reach anyone, so it still dials; the watch's settings warn about this.
- **Settings keep the evidence of a duress disarm behind the PIN.** The last alert and the
  duress code are under Security, which asks for the PIN, because after a duress disarm the
  watch is idle and anyone holding it can open Settings. Whoever forced the duress code may make
  the user open Security with it, so the duress code opens a decoy rather than "Wrong PIN": no
  alert, no duress code, and nothing saved from it. The decoy is built to look like a watch with
  neither; it is not proof against someone who knows the user's real settings.

## Supported versions

Pre-1.0. Only the latest tag is supported; there are no backports.
