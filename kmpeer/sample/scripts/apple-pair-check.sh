#!/bin/bash
#
# On a new pair of simulators: settings and a sign-in cross from the iPhone sample to the watch
# sample, a workout crosses back, and a later change replaces the first.
#
#   apple-pair-check.sh <KmpeerSamplePhone.app>
set -euo pipefail

PHONE_APP=$1
PHONE_ID=io.github.chornge.kmpeer.sample
WATCH_ID=io.github.chornge.kmpeer.sample.watch
TIMEOUT=${PAIR_CHECK_TIMEOUT:-300}

read -r PHONE_TYPE PHONE_RUNTIME WATCH_TYPE WATCH_RUNTIME < <(xcrun simctl list runtimes -j | python3 -I -c '
import json, sys
runtimes = [r for r in json.load(sys.stdin)["runtimes"] if r["isAvailable"]]
runtimes.sort(key=lambda r: [int(p) for p in r["version"].split(".")], reverse=True)
def newest(platform, family):
    for runtime in runtimes:
        types = [d for d in runtime.get("supportedDeviceTypes", []) if d["productFamily"] == family]
        if runtime["platform"] == platform and types:
            return [types[-1]["identifier"], runtime["identifier"]]
    return []
print(*newest("iOS", "iPhone"), *newest("watchOS", "Apple Watch"))
')
[ -n "${WATCH_RUNTIME:-}" ] || {
  echo "error: needs an iOS and a watchOS simulator runtime. Install them with: xcodebuild -downloadPlatform iOS (and watchOS)" >&2
  exit 1
}
PHONE=$(xcrun simctl create kmpeer-sample-phone "$PHONE_TYPE" "$PHONE_RUNTIME")
WATCH=$(xcrun simctl create kmpeer-sample-watch "$WATCH_TYPE" "$WATCH_RUNTIME")
trap 'for sim in "$WATCH" "$PHONE"; do xcrun simctl shutdown "$sim" >/dev/null 2>&1 || true; xcrun simctl delete "$sim" >/dev/null 2>&1 || true; done' EXIT
xcrun simctl pair "$WATCH" "$PHONE" >/dev/null
echo "note: new pair, $PHONE_TYPE and $WATCH_TYPE"

xcrun simctl bootstatus "$PHONE" -b >/dev/null
xcrun simctl bootstatus "$WATCH" -b >/dev/null
xcrun simctl install "$PHONE" "$PHONE_APP"
xcrun simctl install "$WATCH" "$PHONE_APP/Watch/KmpeerSampleWatch.app"

now() { date '+%Y-%m-%d %H:%M:%S'; }

logged() {
  local device=$1 process=$2 since=$3 wanted=$4
  xcrun simctl spawn "$device" log show --start "$since" --style compact \
    --predicate "process == \"$process\" AND eventMessage CONTAINS \"$wanted\"" 2>/dev/null \
    | grep -q "$wanted"
}

explain() {
  local device process
  for device in "$PHONE:KmpeerSamplePhone" "$WATCH:KmpeerSampleWatch"; do
    process=${device#*:}
    echo "--- $process's last lines" >&2
    xcrun simctl spawn "${device%%:*}" log show --last 15m --style compact --predicate \
      "process == \"$process\" AND (eventMessage CONTAINS \"KmpeerSample\" OR eventMessage CONTAINS \"installed\" OR eventMessage CONTAINS \"appInstalled\")" \
      2>/dev/null | tail -25 | cut -c1-240 >&2
  done
}

# WatchConnectivity promises the latest context eventually, not at once, and on a new pair each
# app's view of whether the other is installed flips as they restart. So each step repeats its
# launches until the line appears.
until_logged() {
  local device=$1 process=$2 wanted=$3 deadline=$((SECONDS + TIMEOUT)) since
  shift 3
  while :; do
    since=$(now)
    "$@"
    for _ in 1 2 3 4 5 6 7 8 9 10; do
      if logged "$device" "$process" "$since" "$wanted"; then
        echo "ok:   $process logged \"$wanted\""
        return 0
      fi
      sleep 3
    done
    [ "$SECONDS" -lt "$deadline" ] || {
      echo "FAIL: $process never logged \"$wanted\" within ${TIMEOUT}s" >&2
      explain
      exit 1
    }
  done
}

launch() {
  local device=$1 id=$2
  shift 2
  xcrun simctl terminate "$device" "$id" 2>/dev/null || true
  xcrun simctl launch "$device" "$id" "$@" >/dev/null
}

phone_sends() { launch "$PHONE" "$PHONE_ID" "$@"; sleep 3; launch "$WATCH" "$WATCH_ID"; }
watch_sends() { launch "$WATCH" "$WATCH_ID" "$@"; sleep 3; launch "$PHONE" "$PHONE_ID"; }

echo "--- the iPhone sets mi and green, and signs in"
until_logged "$WATCH" KmpeerSampleWatch "received /settings: units=mi accent=green" \
  phone_sends -units mi -accent green -signIn Ada
until_logged "$WATCH" KmpeerSampleWatch "received /session: Ada" phone_sends -signIn Ada

echo "--- the watch finishes a workout"
until_logged "$PHONE" KmpeerSamplePhone "received /workout: 32 min" watch_sends -finishWorkout YES

echo "--- the iPhone switches to km and pink, replacing what the watch had"
until_logged "$WATCH" KmpeerSampleWatch "received /settings: units=km accent=pink" \
  phone_sends -units km -accent pink

echo "apple-pair-check passed: settings and a sign-in reached the watch, its workout reached the iPhone, and a later change replaced the first"
