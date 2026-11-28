#!/bin/bash
#
# The iPhone -> Apple Watch path end to end, on a paired pair of simulators: the iPhone app
# saves a channel, it crosses WatchConnectivity, and the watch app applies it into its Keychain
# and still has it after a relaunch.
#
# Two phases -- clear, then set -- so a channel left over from an earlier run cannot pass it.
# Each phase waits for the watch to log that it applied the payload, then relaunches the watch
# app and waits for it to report what its Keychain holds. Debug builds only: both apps' log
# lines and the iPhone's -halotapSaveChannel hook are compiled out of Release.
#
#   pair-check.sh <HalotapPhone.app> [phone-udid] [watch-udid]
#
# Without udids it uses the first connected pair. Create one with
#   xcrun simctl pair <watch-udid> <phone-udid>
set -euo pipefail

PHONE_APP=$1
PHONE=${2:-}
WATCH=${3:-}
PHONE_ID=com.halotap.app
WATCH_ID=com.halotap.app.watch
TIMEOUT=${PAIR_CHECK_TIMEOUT:-120}

if [ -z "$PHONE" ] || [ -z "$WATCH" ]; then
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

xcrun simctl boot "$PHONE" 2>/dev/null || true
xcrun simctl boot "$WATCH" 2>/dev/null || true
xcrun simctl install "$PHONE" "$PHONE_APP"
xcrun simctl install "$WATCH" "$PHONE_APP/Watch/Halotap.app"

now() { date '+%Y-%m-%d %H:%M:%S'; }

# Waits until the watch logs $2 after time $1.
await_watch() {
  local since=$1 wanted=$2 waited=0
  while [ "$waited" -lt "$TIMEOUT" ]; do
    if xcrun simctl spawn "$WATCH" log show --start "$since" --style compact \
         --predicate "process == \"Halotap\" AND eventMessage CONTAINS \"$wanted\"" 2>/dev/null \
         | grep -q "$wanted"; then
      echo "ok:   watch logged \"$wanted\""
      return 0
    fi
    sleep 3
    waited=$((waited + 3))
  done
  echo "FAIL: watch never logged \"$wanted\" within ${TIMEOUT}s" >&2
  exit 1
}

relaunch_watch() {
  xcrun simctl terminate "$WATCH" "$WATCH_ID" 2>/dev/null || true
  xcrun simctl launch "$WATCH" "$WATCH_ID" >/dev/null
}

phase() {
  local channel=$1 holds=$2
  echo "--- iPhone saves channel: $channel"
  relaunch_watch
  local sent; sent=$(now)
  xcrun simctl terminate "$PHONE" "$PHONE_ID" 2>/dev/null || true
  xcrun simctl launch "$PHONE" "$PHONE_ID" -halotapSaveChannel "$channel" >/dev/null
  await_watch "$sent" "channel from the iPhone applied"

  local relaunched; relaunched=$(now)
  relaunch_watch
  await_watch "$relaunched" "watch holds $holds channel"
}

phase none no
phase https://example.test/hook webhook
echo "pair-check passed: the iPhone's channel reached the watch's Keychain and survived a relaunch"
