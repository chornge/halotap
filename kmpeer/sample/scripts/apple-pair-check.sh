#!/bin/bash
#
# On a new pair of simulators: settings and a sign-in cross from the iPhone sample to the watch
# sample, a workout crosses back, and a later change replaces the first.
#
#   apple-pair-check.sh <KmpeerSamplePhone.app>
set -euo pipefail

PHONE_APP=$1
WATCH_APP=$PHONE_APP/Watch/KmpeerSampleWatch.app
PHONE_ID=io.github.chornge.kmpeer.sample
WATCH_ID=io.github.chornge.kmpeer.sample.watch
TIMEOUT=${PAIR_CHECK_TIMEOUT:-300}
SETTLE_TIMEOUT=${PAIR_CHECK_SETTLE_TIMEOUT:-600}
PAIRS=3
SIMS=$HOME/Library/Developer/CoreSimulator/Devices
CREATED=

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
trap 'for sim in $CREATED; do xcrun simctl shutdown "$sim" >/dev/null 2>&1 || true; xcrun simctl delete "$sim" >/dev/null 2>&1 || true; done' EXIT

new_pair() {
  PHONE=$(xcrun simctl create kmpeer-sample-phone "$PHONE_TYPE" "$PHONE_RUNTIME")
  WATCH=$(xcrun simctl create kmpeer-sample-watch "$WATCH_TYPE" "$WATCH_RUNTIME")
  CREATED="$CREATED $WATCH $PHONE"
  xcrun simctl pair "$WATCH" "$PHONE" >/dev/null
  echo "note: new pair, $PHONE_TYPE and $WATCH_TYPE"
}

discard_pair() {
  for sim in "$WATCH" "$PHONE"; do
    xcrun simctl shutdown "$sim" >/dev/null 2>&1 || true
    xcrun simctl delete "$sim" >/dev/null 2>&1 || true
  done
}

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
  echo "--- the iPhone's record of the watch app: $(phone_record)" >&2
  echo "--- the watch's record of the iPhone app: $(watch_record)" >&2
}

# WatchConnectivity's appInstalled reads the iPhone's record of the watch's apps, where 2 means
# installed.
phone_record() {
  python3 -I - "$SIMS/$PHONE/data/Library/DeviceRegistry/$WATCH/NanoPreferencesSync/NanoDomains/com.apple.appconduitd.gizmostate" \
    "$WATCH_ID" 2>/dev/null <<'PY' || echo unreadable
import plistlib, sys
with open(sys.argv[1], "rb") as f:
    app = plistlib.load(f).get("ApplicationStates", {}).get(sys.argv[2])
print(plistlib.loads(app)["$top"].get("installStatus") if app else "absent")
PY
}

# Until the watch's record of the iPhone's apps lists this one, the watch's WatchConnectivity
# cancels every incoming context with "Companion app is not installed".
watch_record() {
  local list=$SIMS/$WATCH/data/Library/AppConduit/ACXRemoteAppList.plist
  [ -f "$list" ] || { echo absent; return; }
  python3 -I - "$list" "$PHONE_ID" 2>/dev/null <<'PY' || echo unreadable
import plistlib, sys
with open(sys.argv[1], "rb") as f:
    archive = plistlib.load(f)
objects = archive["$objects"]
apps = objects[objects[archive["$top"]["root"].data]["appList"].data]
print("yes" if sys.argv[2] in (objects[k.data] for k in apps["NS.keys"]) else "no")
PY
}

settled() { [ "$(phone_record)" = 2 ] && [ "$(watch_record)" = yes ]; }

unsettled() {
  if [ "$(phone_record)" != 2 ] && [ "$(watch_record)" != yes ]; then
    echo "neither side recorded the other's app as installed"
  elif [ "$(phone_record)" != 2 ]; then
    echo "the iPhone never recorded the watch app as installed"
  else
    echo "the watch never recorded the iPhone app as installed"
  fi
}

# On a new pair the iPhone can miss the watch app's install, and installing the watch app again
# sends it a new install message. The watch writes its record only when its first sync of the
# iPhone's apps finishes, which can take many minutes on a busy runner, and ignores install messages
# until then. So the iPhone app is installed again only once that record exists without it.
install_apps() {
  local deadline retry
  xcrun simctl bootstatus "$PHONE" -b >/dev/null
  xcrun simctl bootstatus "$WATCH" -b >/dev/null
  xcrun simctl install "$PHONE" "$PHONE_APP"
  xcrun simctl install "$WATCH" "$WATCH_APP"
  deadline=$((SECONDS + SETTLE_TIMEOUT)) retry=$((SECONDS + 60))
  until settled; do
    [ "$SECONDS" -lt "$deadline" ] || return 1
    if [ "$SECONDS" -ge "$retry" ]; then
      if [ "$(phone_record)" != 2 ]; then
        echo "note: the iPhone has not recorded the watch app; installing it again"
        xcrun simctl uninstall "$WATCH" "$WATCH_ID"
        xcrun simctl install "$WATCH" "$WATCH_APP"
      fi
      if [ "$(watch_record)" = no ]; then
        echo "note: the watch's record lacks the iPhone app; installing it again"
        xcrun simctl install "$PHONE" "$PHONE_APP"
      fi
      retry=$((SECONDS + 60))
    fi
    sleep 3
  done
  echo "ok:   each side records the other's app as installed"
}

# On a CI runner a first sync can stall for good, so a pair that has not settled is replaced.
for pair in $(seq "$PAIRS"); do
  new_pair
  install_apps && break
  [ "$pair" -lt "$PAIRS" ] || {
    echo "FAIL: on the last of $PAIRS new pairs, $(unsettled) within ${SETTLE_TIMEOUT}s" >&2
    explain
    exit 1
  }
  echo "note: $(unsettled) within ${SETTLE_TIMEOUT}s; starting over with a new pair"
  discard_pair
done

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
