#!/bin/bash
#
# Pairs the phone emulator with the Wear emulator over adb, as Android Studio's pairing
# assistant does, so the Data Layer can be exercised without Android Studio or hardware.
# The bridge lasts until either emulator restarts; rerun this after a restart, and it only
# reconnects a pair that the Pixel Watch app already knows.
#
#   wear-pair.sh [phone-serial] [watch-serial]
#
# Without serials it uses the one running watch and the one running phone.
set -euo pipefail

ADB=${ADB:-adb}
COMPANION=com.google.android.apps.wear.companion
HOST_PORT=${WEAR_PAIR_PORT:-5602}
TIMEOUT=${WEAR_PAIR_TIMEOUT:-600}

PHONE=${1:-}
WATCH=${2:-}
if [ -z "$PHONE" ] || [ -z "$WATCH" ]; then
  for serial in $("$ADB" devices | awk 'NR > 1 && $2 == "device" { print $1 }'); do
    if "$ADB" -s "$serial" shell getprop ro.build.characteristics | grep -q watch; then
      WATCH=${WATCH:-$serial}
    else
      PHONE=${PHONE:-$serial}
    fi
  done
fi
[ -n "$PHONE" ] && [ -n "$WATCH" ] || {
  echo "error: needs a running phone and watch. Start them with: make android-emulator and make wear-emulator" >&2
  exit 1
}
echo "note: phone $PHONE, watch $WATCH"

"$ADB" -s "$PHONE" shell pm path "$COMPANION" >/dev/null 2>&1 || {
  echo "error: the Google Pixel Watch app is not on the phone. In the phone emulator, sign in to" >&2
  echo "       the Play Store with any Google account and install it, then rerun." >&2
  exit 1
}

pairing_status() {
  "$ADB" -s "$1" shell am broadcast -a com.google.android.gms.wearable.EMULATOR \
    --es operation get-pairing-status
}
refresh() {
  "$ADB" -s "$WATCH" shell am broadcast -a com.google.android.gms.wearable.EMULATOR \
    --es operation refresh-emulator-connection >/dev/null
}

watch_node=$(pairing_status "$WATCH" | sed -nE 's/.*Local:\[([A-Za-z0-9_.-]+)\].*/\1/p' | head -1)
[ -n "$watch_node" ] || { echo "error: the watch reported no Wearable node id; is it fully booted?" >&2; exit 1; }

connected() {
  pairing_status "$PHONE" | grep -q "Peer:\[$watch_node,true,true\]"
}

"$ADB" -s "$PHONE" forward "tcp:$HOST_PORT" tcp:5601 >/dev/null
"$ADB" -s "$WATCH" reverse tcp:5601 "tcp:$HOST_PORT" >/dev/null
refresh
# Pairing fails without it, and `pm clear` on the companion revokes it.
"$ADB" -s "$PHONE" shell pm grant "$COMPANION" android.permission.BLUETOOTH_CONNECT

for _ in 1 2 3 4 5; do
  if connected; then echo "paired: phone and watch are connected"; exit 0; fi
  sleep 2
done

watch_avd=$("$ADB" -s "$WATCH" emu avd name | head -1 | tr -d '\r')
echo "note: not paired yet. Follow the Pixel Watch app's prompts on the phone emulator."
"$ADB" -s "$PHONE" logcat -c
"$ADB" -s "$PHONE" shell am start -n "$COMPANION/.EmulatorActivity" \
  --es emulator-name "\"$watch_avd\"" --es emulator-id "$watch_node" >/dev/null

waited=0
while [ "$waited" -lt "$TIMEOUT" ]; do
  # A pair the Pixel Watch app already knows can reconnect on its own, with no prompt to finish.
  if connected; then echo "paired: phone and watch are connected"; exit 0; fi
  state=$("$ADB" -s "$PHONE" logcat -d | sed -nE 's/.*\[EMULATOR_PAIRING:([A-Z_]+)\].*/\1/p' | tail -1)
  case "$state" in
    SUCCESS) break ;;
    FAILURE|CANCELLED) echo "FAIL: the Pixel Watch app reported pairing $state" >&2; exit 1 ;;
  esac
  sleep 3
  waited=$((waited + 3))
done
[ "$waited" -lt "$TIMEOUT" ] || { echo "FAIL: pairing did not finish within ${TIMEOUT}s" >&2; exit 1; }

for _ in $(seq 1 20); do
  if connected; then echo "paired: phone and watch are connected"; exit 0; fi
  refresh
  sleep 3
done
echo "FAIL: the Pixel Watch app reported success, but the phone does not see the watch connected" >&2
exit 1
