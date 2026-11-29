#!/bin/bash
#
# On paired simulators: the iPhone app saves a channel, it crosses WatchConnectivity, the watch
# holds it in its Keychain across a relaunch, and the watch's confirmation crosses back. Clears
# first so a channel left from an earlier run cannot pass. Debug builds only: the log lines and
# -halotapSaveChannel hook are compiled out of Release.
#
#   pair-check.sh <HalotapPhone.app> [phone-udid] [watch-udid]
#
# Without udids it uses the first connected pair. PAIR_CHECK_NEW_PAIR=1 creates a fresh pair from
# the newest runtimes instead, and deletes it afterwards.
set -euo pipefail

PHONE_APP=$1
PHONE=${2:-}
WATCH=${3:-}
PHONE_ID=com.halotap.app
WATCH_ID=com.halotap.app.watch
TIMEOUT=${PAIR_CHECK_TIMEOUT:-120}

if [ -n "${PAIR_CHECK_NEW_PAIR:-}" ]; then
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
  PHONE=$(xcrun simctl create halotap-pair-phone "$PHONE_TYPE" "$PHONE_RUNTIME")
  WATCH=$(xcrun simctl create halotap-pair-watch "$WATCH_TYPE" "$WATCH_RUNTIME")
  trap 'for sim in "$WATCH" "$PHONE"; do xcrun simctl shutdown "$sim" >/dev/null 2>&1 || true; xcrun simctl delete "$sim" >/dev/null 2>&1 || true; done' EXIT
  xcrun simctl pair "$WATCH" "$PHONE" >/dev/null
  echo "note: new pair, $PHONE_TYPE on $PHONE_RUNTIME and $WATCH_TYPE on $WATCH_RUNTIME"
elif [ -z "$PHONE" ] || [ -z "$WATCH" ]; then
  read -r PHONE WATCH < <(xcrun simctl list pairs -j | python3 -I -c '
import json, sys
pairs = json.load(sys.stdin)["pairs"].values()
ready = [p for p in pairs if "unavailable" not in p["state"]]
ready.sort(key=lambda p: "connected" not in p["state"])
if ready: print(ready[0]["phone"]["udid"], ready[0]["watch"]["udid"])
')
fi
[ -n "$PHONE" ] && [ -n "$WATCH" ] || {
  echo "error: no paired simulators. Create a pair with: xcrun simctl pair <watch-udid> <phone-udid>" >&2
  exit 1
}
echo "note: iPhone $PHONE, watch $WATCH"

xcrun simctl bootstatus "$PHONE" -b >/dev/null
xcrun simctl bootstatus "$WATCH" -b >/dev/null
xcrun simctl install "$PHONE" "$PHONE_APP"
xcrun simctl install "$WATCH" "$PHONE_APP/Watch/Halotap.app"

now() { date '+%Y-%m-%d %H:%M:%S'; }

logged() {
  local device=$1 process=$2 since=$3 wanted=$4
  xcrun simctl spawn "$device" log show --start "$since" --style compact \
    --predicate "process == \"$process\" AND eventMessage CONTAINS \"$wanted\"" 2>/dev/null \
    | grep -q "$wanted"
}

explain() {
  local device process
  for device in "$PHONE:HalotapPhone" "$WATCH:Halotap"; do
    process=${device#*:}
    echo "--- $process's last sync lines" >&2
    xcrun simctl spawn "${device%%:*}" log show --last 15m --style compact --predicate \
      "process == \"$process\" AND (eventMessage CONTAINS \"HalotapSync\" OR eventMessage CONTAINS \"installed\" OR eventMessage CONTAINS \"appInstalled\" OR eventMessage CONTAINS \"activat\")" \
      2>/dev/null | tail -25 | cut -c1-240 >&2
  done
  xcrun simctl list pairs | grep -B1 -A2 "$WATCH" >&2
}

await_log() {
  local device=$1 process=$2 who=$3 since=$4 wanted=$5 deadline=$((SECONDS + TIMEOUT))
  while [ "$SECONDS" -lt "$deadline" ]; do
    if logged "$device" "$process" "$since" "$wanted"; then
      echo "ok:   $who logged \"$wanted\""
      return 0
    fi
    sleep 3
  done
  echo "FAIL: $who never logged \"$wanted\" within ${TIMEOUT}s" >&2
  explain
  exit 1
}

await_watch() { await_log "$WATCH" Halotap watch "$@"; }

relaunch_watch() {
  xcrun simctl terminate "$WATCH" "$WATCH_ID" 2>/dev/null || true
  xcrun simctl launch "$WATCH" "$WATCH_ID" >/dev/null
}

# WatchConnectivity promises the latest context eventually, not at once, and on a new pair each
# app's view of whether the other is installed flips as they restart. So each phase relaunches
# both until the watch has confirmed the very channel this iPhone process sent.
phase() {
  local channel=$1 holds=$2 deadline=$((SECONDS + TIMEOUT)) sent
  echo "--- iPhone saves channel: $channel"
  while :; do
    sent=$(now)
    xcrun simctl terminate "$PHONE" "$PHONE_ID" 2>/dev/null || true
    xcrun simctl launch "$PHONE" "$PHONE_ID" -halotapSaveChannel "$channel" >/dev/null
    sleep 3
    relaunch_watch
    for _ in 1 2 3 4 5 6 7 8 9 10; do
      logged "$PHONE" HalotapPhone "$sent" "the watch has the latest channel" && break 2
      sleep 3
    done
    [ "$SECONDS" -lt "$deadline" ] || {
      echo "FAIL: the watch never confirmed $channel within ${TIMEOUT}s" >&2
      explain
      exit 1
    }
  done
  echo "ok:   the watch confirmed $channel"

  local relaunched; relaunched=$(now)
  relaunch_watch
  await_watch "$relaunched" "watch holds $holds channel"
}

phase none no
phase https://example.test/hook webhook
echo "pair-check passed: the iPhone's channel reached the watch's Keychain, survived a relaunch, and the watch confirmed it back"
