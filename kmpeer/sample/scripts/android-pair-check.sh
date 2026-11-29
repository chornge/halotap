#!/bin/bash
#
# On a paired phone and Wear OS emulator (scripts/wear-pair.sh): settings and a sign-in cross
# from the phone sample to the closed watch sample, and a workout crosses back to the closed
# phone sample.
#
#   android-pair-check.sh <phone.apk> <wear.apk> [phone-serial] [watch-serial]
set -euo pipefail

ADB=${ADB:-adb}
PHONE_APK=$1
WEAR_APK=$2
PHONE=${3:-}
WATCH=${4:-}
APP_ID=io.github.chornge.kmpeer.sample
TIMEOUT=${PAIR_CHECK_TIMEOUT:-180}

if [ -z "$PHONE" ] || [ -z "$WATCH" ]; then
  for serial in $("$ADB" devices | awk 'NR > 1 && $2 == "device" { print $1 }'); do
    if "$ADB" -s "$serial" shell getprop ro.build.characteristics | grep -q watch; then
      WATCH=${WATCH:-$serial}
    else
      PHONE=${PHONE:-$serial}
    fi
  done
fi
[ -n "$PHONE" ] && [ -n "$WATCH" ] || { echo "error: needs a running, paired phone and watch emulator" >&2; exit 1; }
echo "note: phone $PHONE, watch $WATCH"

# Fresh installs: the Data Layer drops a payload identical to the one it holds, so a value left
# by an earlier run would never be delivered again.
for serial in "$PHONE" "$WATCH"; do "$ADB" -s "$serial" uninstall "$APP_ID" >/dev/null 2>&1 || true; done
"$ADB" -s "$PHONE" install "$PHONE_APK" >/dev/null
"$ADB" -s "$WATCH" install "$WEAR_APK" >/dev/null

await() {
  local serial=$1 wanted=$2 start=$SECONDS
  until "$ADB" -s "$serial" logcat -d -s KmpeerSample:I | grep -q "$wanted"; do
    [ "$((SECONDS - start))" -lt "$TIMEOUT" ] || { echo "FAIL: $serial never logged \"$wanted\" within ${TIMEOUT}s" >&2; exit 1; }
    sleep 2
  done
  echo "ok:   $serial logged \"$wanted\" after $((SECONDS - start))s"
}

echo "--- watch app closed: the phone sets mi, green and signs in"
"$ADB" -s "$WATCH" shell am force-stop "$APP_ID"
"$ADB" -s "$WATCH" logcat -c
"$ADB" -s "$PHONE" shell am start -S -n "$APP_ID/$APP_ID.android.MainActivity" \
  --es units mi --es accent green --es signIn Ada >/dev/null
await "$WATCH" "received /settings: units=mi accent=green"
await "$WATCH" "received /session: Ada"

echo "--- phone app closed: the watch finishes a workout"
"$ADB" -s "$PHONE" shell am force-stop "$APP_ID"
"$ADB" -s "$PHONE" logcat -c
"$ADB" -s "$WATCH" shell am start -S -n "$APP_ID/$APP_ID.wear.MainActivity" --ez finish true >/dev/null
await "$PHONE" "received /workout: 32 min"

echo "android-pair-check passed: settings and a sign-in woke the closed watch app, and its workout woke the closed phone app"
