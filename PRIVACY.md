# Privacy

Short version: Halotap has no servers, no analytics, and no account. Your settings travel only
between your own phone and watch, and nothing else leaves your devices unless you are in
trouble, or unless you configured somewhere for it to go.

## What it stores, and where

| Data | Where | Why |
| --- | --- | --- |
| Disarm PIN | Only on the watch | To check what you type |
| Duress code, if set | Only on the watch | Same |
| Emergency contacts you choose | On the watch, and on Wear OS also in the Android phone app that chose them | So a breach has somewhere to go |
| Alert message, if written | Same as the contacts | So the alert says what you want it to |
| Alert channel, if set: a webhook URL or Twilio credentials | On the watch, and in the phone app that set it (the Android phone app or the iPhone app) | So a breach can reach it |
| The last alert | On the watch | So you can see what a breach did |
| Whether a hold is in progress | Plain app storage on the watch, as a clock reading | So an incoming call does not silently end your session |
| The last broken hold, on Apple Watch: when it broke, what watchOS reported and how long Halotap took to be active again | Plain app storage on the watch | So you can see why a hold ended |

How it is protected:

- **On Android**, the watch and phone apps encrypt every setting with AES-GCM under a
  non-exportable Android Keystore key. Android backup is disabled for both apps, so none of it
  is copied off the device.
- **On Apple Watch and iPhone**, settings are Keychain items that stay on that device
  (`kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly`), encrypted by the system Keychain.

## What travels between your phone and watch

- **Wear OS:** the Android phone app sends the contacts, the alert message and the alert
  channel to the watch over the Wearable Data Layer, part of Google Play services. Nearby, that
  is a direct link between the two. When they are apart but both online, Google's servers carry
  it. The phone also tells the watch whether it may send texts, and a watch that cannot text
  hands a breach to the phone, which texts the contacts and reports back.
- **Apple Watch:** the iPhone app sends the alert channel to the watch over Apple's
  WatchConnectivity, and the watch confirms it back. The contacts, the message and both codes
  never leave the watch.

## What leaves your devices

Nothing else, until a breach. When one happens:

- **Text messages** to the contacts you chose, from the watch's own cellular line or from your
  Android phone, through your carrier. Halotap does not see them.
- **A request to your alert channel**, only if you set one. With Twilio, your credentials go to
  Twilio, which sends the texts. With a webhook, the breach and your contact list are posted to
  the URL you supplied and nowhere else.
- **A phone call** on Apple Watch, to your first contact, placed through the system dialer. A
  duress breach skips the call when an alert channel is set.

The message says a breach happened and why. It does not include your location: Halotap does
not request location permission at all.

## What it never does

- No analytics, telemetry, crash reporting, or advertising identifiers
- No account, no login, no cloud storage
- On Android, no `READ_CONTACTS` permission. Contacts are chosen through the system picker,
  which hands back only the one you picked. Apple Watch has no picker, so it asks for access to
  your Contacts to list them on the watch. What it reads stays on the watch, apart from the
  contacts you choose, which an alert sends to your alert channel.
- No network access of its own, except to an alert channel you set yourself. The settings
  above travel through Google Play services or WatchConnectivity.

## Permissions, and why

| App | Permission | Why |
| --- | --- | --- |
| Wear OS watch | `SEND_SMS` | To text your contacts on a breach, with no tap required. A tap is useless when you cannot act. |
| Wear OS watch | `INTERNET` | To reach an alert channel you set |
| Wear OS watch | `SCHEDULE_EXACT_ALARM` | So the breach alarm is exact where the system grants it. Never requested: without it, an alarm due within ten seconds is not delayed anyway. |
| Wear OS watch | `RECEIVE_BOOT_COMPLETED`, `POST_NOTIFICATIONS` | To tell you after a restart that it stopped watching |
| Wear OS watch | `WAKE_LOCK`, `VIBRATE` | To keep the watch awake while it sends an alert, and to tap the wrist every two seconds during a hold and twice for a wrong PIN. |
| Android phone | `SEND_SMS` | To text your contacts for a watch that cannot text itself. Asked for only when you allow texting. |
| Apple Watch | Contacts | To list your contacts so you can choose who to alert |
| Apple Watch | Notifications | To tell you a breach deadline passed while Halotap was closed |

## Your data is yours

Everything is on your devices. On Android, uninstalling removes all of it, and clearing app data
removes the Keystore key, which makes anything stored unreadable and returns the app to setup.
On Apple devices, the Keychain can keep the settings after the app is deleted, so a reinstall
may find them still there.

## Changes

Material changes will be noted in [CHANGELOG.md](CHANGELOG.md). Questions:
christianmbaba@live.com.
