#!/bin/bash
#
# W5 of docs/hardware-test-plan.md, on emulators: settings the phone app saves cross the real
# Data Layer to a watch app that is not running, and changes made while the watch is unreachable
# arrive once it is back. Then the other way: a breach on a watch that cannot text is handed to
# the phone, which texts it, and one recalled by a disarm while the phone is out of reach is
# never texted once it is back.
# Needs a pair bridged by wear-pair.sh, and the debug build of both apps (the test receivers
# exist only there).
#
#   wear-pair-check.sh <phone.apk> <watch.apk> [phone-serial] [watch-serial]
set -euo pipefail

ADB=${ADB:-adb}
APP_ID=com.halotap.app
WATCH_ACTIVITY=$APP_ID/$APP_ID.wear.MainActivity
HOST_PORT=${WEAR_PAIR_PORT:-5602}
TIMEOUT=${WEAR_PAIR_CHECK_TIMEOUT:-120}
# Long enough that an item sent over a bridge still up would have landed; it lands in seconds.
OFFLINE_WAIT=${WEAR_PAIR_OFFLINE_WAIT:-20}

PHONE_APK=$1
WATCH_APK=$2
PHONE=${3:-}
WATCH=${4:-}
if [ -z "$PHONE" ] || [ -z "$WATCH" ]; then
  for serial in $("$ADB" devices | awk 'NR > 1 && $2 == "device" { print $1 }'); do
    if "$ADB" -s "$serial" shell getprop ro.build.characteristics | grep -q watch; then
      WATCH=${WATCH:-$serial}
    else
      PHONE=${PHONE:-$serial}
    fi
  done
fi
[ -n "$PHONE" ] && [ -n "$WATCH" ] || { echo "error: needs a running phone and watch" >&2; exit 1; }
echo "note: phone $PHONE, watch $WATCH"

pairing_status() {
  "$ADB" -s "$PHONE" shell am broadcast -a com.google.android.gms.wearable.EMULATOR \
    --es operation get-pairing-status
}
refresh() {
  "$ADB" -s "$WATCH" shell am broadcast -a com.google.android.gms.wearable.EMULATOR \
    --es operation refresh-emulator-connection >/dev/null
}
watch_node=$("$ADB" -s "$WATCH" shell am broadcast -a com.google.android.gms.wearable.EMULATOR \
  --es operation get-pairing-status | sed -nE 's/.*Local:\[([A-Za-z0-9_.-]+)\].*/\1/p' | head -1)

# Peer:[node,connected,enabled]. The order is not documented; a disconnect flips the second.
# Deadlines are wall-clock: on a loaded emulator one adb call can take longer than the poll.
await_link() {
  local wanted=$1 deadline=$((SECONDS + TIMEOUT))
  while [ "$SECONDS" -lt "$deadline" ]; do
    if pairing_status | grep -q "Peer:\[$watch_node,$wanted,true\]"; then return 0; fi
    sleep 2
  done
  echo "FAIL: the phone never saw the watch connected=$wanted within ${TIMEOUT}s" >&2
  return 1
}

[ -n "$watch_node" ] && await_link true || { echo "error: not paired. Run: make wear-pair" >&2; exit 1; }

"$ADB" -s "$PHONE" install -r "$PHONE_APK" >/dev/null
"$ADB" -s "$WATCH" install -r "$WATCH_APK" >/dev/null

# Opened once, as at setup: a never-launched app is in the stopped state, which no real user's
# watch app is in, and Play services will not start a stopped app's listener.
"$ADB" -s "$WATCH" shell am start -W -n "$WATCH_ACTIVITY" >/dev/null
"$ADB" -s "$WATCH" shell input keyevent KEYCODE_HOME
# Screen off, as a watch mostly is. An emulator drawing its watch face starves everything else,
# and its log churns fast enough to push out the line this check waits for.
"$ADB" -s "$WATCH" shell input keyevent KEYCODE_SLEEP

# `am kill` only stops a process that is idle in the background, and one that just delivered a
# payload is still finishing its service, so it is retried. Never force-stop: a force-stopped
# app is in the stopped state, where Play services will not wake it, unlike any real closed app.
watch_app_down() {
  local deadline=$((SECONDS + 30))
  while [ "$SECONDS" -lt "$deadline" ]; do
    "$ADB" -s "$WATCH" shell am kill "$APP_ID"
    "$ADB" -s "$WATCH" shell pidof "$APP_ID" >/dev/null || return 0
    sleep 2
  done
  echo "FAIL: the watch app is still running, so delivery to a closed app is not being tested" >&2
  exit 1
}

send() {
  "$ADB" -s "$WATCH" logcat -c
  "$ADB" -s "$PHONE" shell am broadcast -n "$APP_ID/.sync.SyncTestReceiver" "$@" >/dev/null
}

applied() {
  "$ADB" -s "$WATCH" logcat -d -s HalotapSync:I | grep -q "settings applied from the phone, $1 contact(s)"
}

await_applied() {
  local contacts=$1 start=$SECONDS
  while [ "$SECONDS" -lt "$((start + TIMEOUT))" ]; do
    if applied "$contacts"; then
      echo "ok:   watch applied $contacts contact(s) after $((SECONDS - start))s"
      return 0
    fi
    sleep 2
  done
  echo "FAIL: the watch never applied $contacts contact(s) within ${TIMEOUT}s" >&2
  "$ADB" -s "$PHONE" logcat -d -s HalotapSync >&2 || true
  exit 1
}

echo "--- connected, watch app closed: two contacts, a message and a webhook"
watch_app_down
send --ei contacts 2 --es message "Pair check" --es webhook https://example.test/hook
await_applied 2

reconnect() {
  "$ADB" -s "$WATCH" shell cmd connectivity airplane-mode disable
  "$ADB" -s "$WATCH" reverse tcp:5601 "tcp:$HOST_PORT" >/dev/null
  refresh
}

# Airplane mode as well as the bridge: with only the bridge gone, the Data Layer still reaches
# the watch through Google's cloud node, as it does for a real watch on Wi-Fi.
echo "--- disconnected: one contact"
trap 'reconnect >/dev/null 2>&1' EXIT
"$ADB" -s "$WATCH" shell cmd connectivity airplane-mode enable
"$ADB" -s "$WATCH" reverse --remove tcp:5601
refresh
await_link false || exit 1
watch_app_down
send --ei contacts 1
sleep "$OFFLINE_WAIT"
if applied 1; then
  echo "FAIL: the change arrived while the watch was disconnected, so the bridge never went down" >&2
  exit 1
fi
echo "ok:   nothing arrived in ${OFFLINE_WAIT}s offline"
reconnect
await_link true || exit 1
await_applied 1

# SettingsSync.KEY_STAMP exists for this case: without it, a payload whose only change is a
# removal would not be delivered.
echo "--- connected: the last contact removed"
watch_app_down
send --ei contacts 0
await_applied 0

echo "--- watch breach, texted by the phone"
"$ADB" -s "$PHONE" shell pm grant "$APP_ID" android.permission.SEND_SMS
# The emulator watch has a SIM; without SMS permission it cannot text, so its breach goes to the phone.
"$ADB" -s "$WATCH" shell pm revoke "$APP_ID" android.permission.SEND_SMS 2>/dev/null || true
watch_app_down
send --ei contacts 1
await_applied 1
"$ADB" -s "$PHONE" logcat -c
"$ADB" -s "$WATCH" logcat -c
"$ADB" -s "$WATCH" shell am broadcast -n "$APP_ID/$APP_ID.wear.alarm.BreachTestReceiver" >/dev/null

start=$SECONDS
relayed=""
while [ -z "$relayed" ] && [ "$SECONDS" -lt "$((start + TIMEOUT))" ]; do
  relayed=$("$ADB" -s "$PHONE" logcat -d -s HalotapRelay:I | grep -m1 "breach relayed" || true)
  [ -n "$relayed" ] || sleep 2
done
case "$relayed" in
  *"breach relayed: sent"*|*"breach relayed: unconfirmed"*)
    echo "ok:   phone ${relayed#*HalotapRelay: } after $((SECONDS - start))s" ;;
  "")
    echo "FAIL: the phone never texted the watch's breach within ${TIMEOUT}s" >&2
    "$ADB" -s "$WATCH" logcat -d -s HalotapEscalation:I >&2 || true
    exit 1 ;;
  *)
    echo "FAIL: the phone got the breach but could not text it: ${relayed#*HalotapRelay: }" >&2
    exit 1 ;;
esac

reported=""
while [ -z "$reported" ] && [ "$SECONDS" -lt "$((start + TIMEOUT))" ]; do
  reported=$("$ADB" -s "$WATCH" logcat -d -s HalotapRelay:I | grep -m1 "phone's breach result" || true)
  [ -n "$reported" ] || sleep 2
done
case "$reported" in
  *"result: texted"*|*"result: unconfirmed"*) echo "ok:   watch heard back: ${reported#*HalotapRelay: }" ;;
  "") echo "FAIL: the watch never heard back from the phone within ${TIMEOUT}s" >&2; exit 1 ;;
  *) echo "FAIL: the watch heard back an outcome the phone never logged: ${reported#*HalotapRelay: }" >&2; exit 1 ;;
esac

await_log() {
  local serial=$1 tag=$2 line=$3 start=$SECONDS
  while [ "$SECONDS" -lt "$((start + TIMEOUT))" ]; do
    if "$ADB" -s "$serial" logcat -d -s "$tag:I" | grep -q "$line"; then return 0; fi
    sleep 2
  done
  echo "FAIL: never logged \"$line\" within ${TIMEOUT}s" >&2
  return 1
}

echo "--- watch breach recalled by a disarm while the phone is out of reach"
"$ADB" -s "$WATCH" shell cmd connectivity airplane-mode enable
"$ADB" -s "$WATCH" reverse --remove tcp:5601
refresh
await_link false || exit 1
"$ADB" -s "$PHONE" logcat -c
"$ADB" -s "$WATCH" logcat -c
"$ADB" -s "$WATCH" shell am broadcast -n "$APP_ID/$APP_ID.wear.alarm.BreachTestReceiver" >/dev/null
await_log "$WATCH" HalotapEscalation "escalation finished" || exit 1
"$ADB" -s "$WATCH" shell am broadcast -n "$APP_ID/$APP_ID.wear.alarm.BreachTestReceiver" \
  --ez disarm true >/dev/null
await_log "$WATCH" HalotapEscalation "breach recalled from the phone" || exit 1
reconnect
await_link true || exit 1
await_log "$PHONE" HalotapRelay "breach relay recalled before texting" || {
  "$ADB" -s "$PHONE" logcat -d -s HalotapRelay:I >&2 || true
  exit 1
}
if "$ADB" -s "$PHONE" logcat -d -s HalotapRelay:I | grep -q "breach relayed"; then
  echo "FAIL: the phone texted a breach the watch had recalled" >&2
  exit 1
fi
echo "ok:   phone got only the recall and texted no one"
await_log "$WATCH" HalotapRelay "phone's breach result: recalled" || exit 1
echo "ok:   watch heard back that the phone did not text"

echo "wear-pair-check passed: settings reached a closed watch app and survived a disconnect, the watch's breach reached the phone, which reported back, and a recalled breach was never texted"
