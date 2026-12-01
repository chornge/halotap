# kmpeer

*Pronounced "compeer": an equal or close companion.*

Send a value from a phone app to its watch app, or back, with one Kotlin call that works on
**Wear OS and Apple Watch**. Only the newest value crosses, and it arrives even if the other app
was closed or out of range when it changed. Underneath are Google's Wearable Data Layer and
Apple's WatchConnectivity, the latter written in Kotlin/Native rather than Swift, so a KMP app
shares one `PeerLink` contract in `commonMain` and creates the platform link at startup.

<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/kmpeer-dark.gif">
    <img src="docs/kmpeer-light.gif" width="820" alt="A phone and a watch side by side. Units set on the phone reach the watch; of three quick accent changes only the last one crosses; the phone, then the watch, flip from Android and Wear OS to iPhone and Apple Watch while the unchanged publish call is highlighted; a sign-in token waits while the watch is away and arrives when it is back; and a workout summary travels from the watch to the phone.">
  </picture>
</p>

> Currently lives inside [Halotap](../README.md) until it has proven itself, and is not on
> Maven Central yet. See [Adding it today](#adding-it-today).

```kotlin
interface PeerLink {
    suspend fun publish(path: String, payload: Map<String, Any?>)   // last write wins
    suspend fun received(path: String): List<Map<String, Any?>>     // catch up on launch
}
```

## What it is for

Anything where **the newest value is the only one that matters**, and the other device should
have it even if it was closed, asleep or out of range when it changed:

- **Configure on the phone, use on the watch.** Server URLs, API keys and endpoints,
  preferences, units. Things nobody should have to type on a watch. (This is Halotap's own use:
  an iPhone sets the alert channel an Apple Watch uses when its wearer does not disarm.)
- **Sign in on the phone, not the watch.** Hand a session or refresh token to the watch, which
  stores it in its own Keystore or Keychain on arrival.
- **Glanceable watch screens.** The phone fetches; the watch shows the latest. Next departure,
  order status, a game score, a smart-home device list.
- **Plans pushed to the wrist.** A workout plan, a medication schedule, a packing list. Data,
  not live sensors.
- **Watch -> phone summaries.** A tally, a check-in, a finished workout. The same API works
  in both directions.
- **KMP teams shipping both watches.** One sync contract in `commonMain` instead of two
  native pipelines that drift apart.

## What it is not

- **Not messaging or streaming.** Two quick publishes may arrive as only the second. For
  request/response or live data, use `MessageClient` or `sendMessage` alongside kmpeer; on
  Apple, pass your own `WCSession` delegate to `start` (see [Using it](#using-it)).
- **Not file transfer.**
- **No delete.** A value stays with the other side until you publish over it, which matters for
  a token: at sign-out, publish a payload without it.
- **Not cross-ecosystem.** A Wear OS watch cannot talk to an iPhone, nor an Apple Watch to an
  Android phone; neither OS allows it, so no library can.

## Using it

**Android** (phone and Wear OS watch; both apps must share an applicationId and signing key):

```kotlin
// In Application.onCreate: a payload that wakes a closed app arrives just after it.
Kmpeer.start { path, payload -> /* idempotent; may block */ }

// publish is suspend, so call it from a coroutine, e.g. lifecycleScope.launch { ... }.
val link: PeerLink = DataLayerLink(context)
link.publish("/myapp/settings", mapOf("server" to url, "units" to "metric", "version" to 3))
```

No manifest entry is needed: kmpeer's own listener service merges into the app. It receives
every path, including ones the app writes with `DataClient` directly, so check `path` in the
receiver. `received` on Android also returns what this device itself published.

**Apple** (iPhone and its Apple Watch app), from Kotlin or Swift:

```swift
Kmpeer.shared.start { path, payload in /* idempotent; on the main queue */ }   // at launch
try await SessionLink().publish(path: "/myapp/settings", payload: ["server": url])
```

An app with its own WatchConnectivity delegate, for `sendMessage` or transfers, passes it to
`start` instead of setting it on `WCSession.default`, which would cut kmpeer off:

```swift
Kmpeer.shared.start(receiver: { path, payload in /* ... */ }, forwardingTo: self)
```

Your delegate then gets every call kmpeer does not implement (messages, user info, files,
reachability) and the activation and install changes kmpeer also handles. The application
context stays with kmpeer.

Call `start` before using a `SessionLink`; until then publishing throws. Every `SessionLink`
shares the app's one WatchConnectivity session, so make as many as is convenient, and depend on
`PeerLink` so tests can swap in a fake. Build payloads in Kotlin where you can: Halotap and the
sample do, and payloads built in Swift are not covered by tests yet.

[`sample/`](sample) is the animation above as four real apps, Android and Apple, phone and
watch, with one sync contract between them. `make kmpeer-sample-check` runs the Apple pair on
paired simulators, in CI, and `make kmpeer-sample-wear-check` the Android pair on paired
emulators, locally.

### Adding it today

Until it is published, include `kmpeer/` in your build as a Gradle subproject. It expects:

- Kotlin 2.4 and AGP 9, with the `com.android.kotlin.multiplatform.library` plugin, and its
  versions from a catalog with the aliases its `build.gradle.kts` uses.
- Android compileSdk 37 and minSdk 24; the sample's Apple apps target iOS 17 and watchOS 11.
- On Apple, one Kotlin framework that depends on kmpeer with `api` and lists it in `export`, so
  Swift sees `Kmpeer` and `SessionLink`. Two Kotlin frameworks in one app carry two runtimes.
- The watch app embedded in the iPhone app, with `WKCompanionAppBundleIdentifier` set.

## What it carries

| Sent as                          | Arrives as                        |
|----------------------------------|-----------------------------------|
| `String`                         | `String`                          |
| `Boolean`                        | `Boolean`                         |
| `Byte`, `Short`, `Int`, `Long`   | `Long`                            |
| `Float`, `Double` (finite)       | `Double`, or `Long` when whole and within `Long`'s range |
| `List<String>`, `Array<String>`  | `List<String>`                    |
| `null`                           | key absent                        |

Anything else is refused **on the sending side**, naming the key, rather than lost on the wire.
Read a floating-point value as `Number`, since `2.0` arrives as `2L`. A `Float` is widened, so
`0.1f` arrives as `0.10000000149011612`.

Publishing exactly what the other side already holds delivers nothing on Android: the Data Layer
drops an identical item. For latest state that is the point. If every publish must arrive, as
with a "sync now" button, put something in the payload that changes, such as a timestamp. On
Apple the reverse can happen: publishing any path redelivers every path, so receivers may see
values that did not change.

## The traps it handles

Each of these is a silent failure, and most only show up between two real devices:

- **WatchConnectivity keeps a number's value but not its type.** It hands each number back in
  the smallest type that holds it exactly: 32 with the same type code as a Boolean, 2.0 as an
  integer and 5,000,000,000 as a float. A receiver reading `as? Int` or `as? Double` refuses
  some values and not others. kmpeer delivers every whole number as `Long` and any other as
  `Double`, on both platforms, and a Boolean only when one was sent.
- **A property list cannot hold `null`.** kmpeer drops nulls on send, on both platforms, so
  "absent" means the same thing everywhere.
- **Kotlin/Native's bridged `Map`/`List` serialize to a binary property list nothing can read
  back**, while XML serialization of the same object looks perfect.
- **Every `NSNumber` that passes through Kotlin becomes Kotlin's own subclass**, even
  `kCFBooleanTrue`, and the property-list writer then stores `true` as the integer `1`.
  kmpeer has Foundation build the dictionary from JSON text, so Kotlin never holds the values
  and `true` arrives as `true`.
- **Apple keeps one application context per app.** Publishing one path must carry the others
  along, or it silently erases them.
- **WCSession fails every call before activation completes.** kmpeer queues until it has.
- **WCSession refuses a context while the other app is not installed**, which is exactly when a
  user who has just installed both is setting things up. kmpeer holds the latest one and sends
  it once the app is there. Unlike the Data Layer, the hold is in memory, so it is lost if the
  sending app is closed first.
- **iOS requires delegate methods watchOS does not have**, so one delegate cannot serve both.
- **WCSession holds its delegate weakly.** Lose the reference and delivery stops, silently.
- **WCSession takes one delegate per app**, so a library that sets its own silently takes
  messages away from the app's. kmpeer's passes everything it does not handle to yours.
- **Swift cannot catch an undeclared Kotlin exception** from a `suspend` function; it crashes.
  Every call that can throw is annotated with `@Throws`.

The property-list traps are pinned by tests that round-trip payloads through a binary property
list, and the number types WatchConnectivity hands back by tests that build them directly
(`src/appleTest`), so a Kotlin/Native change that alters either behavior fails a build rather
than a delivery.

## Dependencies

None beyond the platforms' own transports (`play-services-wearable` on Android). No
kotlinx-coroutines: `suspend` is stdlib, and every platform callback maps onto a continuation.

## Status

Tested in CI on the iOS and watchOS simulators, a Wear OS emulator, and a paired iPhone and
Apple Watch simulator, both by Halotap and by the [sample](sample) on its own; the portable-value
rules also run as Android host tests. A phone and Wear OS emulator paired over the real Data
Layer are checked locally, by Halotap and by the sample. **Not yet tested between real paired
devices**, which is the step before it is extracted and published as `io.github.chornge:kmpeer`.

The animation at the top is drawn by `docs/demo/demo.html` and rendered with
`node docs/demo/render.mjs`, which needs Node 22, Chrome and ffmpeg.

Apache-2.0.
