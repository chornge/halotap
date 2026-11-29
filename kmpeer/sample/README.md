# kmpeer sample

The animation in [kmpeer's README](../README.md), as four real apps: an Android phone and a
Wear OS watch, an iPhone and an Apple Watch. The phone sets units and an accent color and signs
in; the watch uses them, and sends a finished workout back.

| | Phone | Watch |
| --- | --- | --- |
| Android | [`android/`](android) | [`wear/`](wear) |
| Apple | [`apple/Phone`](apple/Phone) | [`apple/Watch`](apple/Watch) |

All four share one sync contract, [`shared/`](shared/src/commonMain/kotlin/io/github/chornge/kmpeer/sample/Sample.kt):
three paths and the payloads on them, written once in `commonMain`.

## Running it

From the repository root:

```bash
make kmpeer-sample-android        # both Android APKs
make kmpeer-sample-apple          # the iPhone app, with the watch app embedded
```

Install the two Android APKs on a paired phone and watch, or run the `KmpeerSamplePhone` scheme
in Xcode on a paired iPhone and Apple Watch, simulators or real devices.

## Checking it

```bash
make kmpeer-sample-check          # a new pair of iPhone and Apple Watch simulators
make kmpeer-sample-wear-check     # paired phone and Wear OS emulators (make wear-pair first)
```

Each drives the apps through launch arguments or intent extras and reads their logs: the
settings and sign-in reach the watch, the workout reaches the phone, and on Android both arrive
with the receiving app closed. CI runs the Apple check on every change.
