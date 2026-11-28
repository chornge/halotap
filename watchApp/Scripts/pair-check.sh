#!/bin/bash
#
# On paired simulators: the iPhone app saves a channel, it crosses WatchConnectivity, the watch
# holds it in its Keychain across a relaunch, and the watch's confirmation crosses back. Clears
# first so a channel left from an earlier run cannot pass. Debug builds only: the log lines and
# -halotapSaveChannel hook are compiled out of Release.
#
#   pair-check.sh <HalotapPhone.app> [phone-udid] [watch-udid]
#
# Without udids it uses the first connected pair.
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

await_log() {
  local device=$1 process=$2 who=$3 since=$4 wanted=$5 deadline=$((SECONDS + TIMEOUT))
  while [ "$SECONDS" -lt "$deadline" ]; do
    if xcrun simctl spawn "$device" log show --start "$since" --style compact \
         --predicate "process == \"$process\" AND eventMessage CONTAINS \"$wanted\"" 2>/dev/null \
         | grep -q "$wanted"; then
      echo "ok:   $who logged \"$wanted\""
      return 0
    fi
    sleep 3
  done
  echo "FAIL: $who never logged \"$wanted\" within ${TIMEOUT}s" >&2
  exit 1
}

await_watch() { await_log "$WATCH" Halotap watch "$@"; }
await_phone() { await_log "$PHONE" HalotapPhone iPhone "$@"; }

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
  await_phone "$sent" "the watch confirmed the channel"

  local relaunched; relaunched=$(now)
  relaunch_watch
  await_watch "$relaunched" "watch holds $holds channel"
}

phase none no
phase https://example.test/hook webhook
echo "pair-check passed: the iPhone's channel reached the watch's Keychain, survived a relaunch, and the watch confirmed it back"
