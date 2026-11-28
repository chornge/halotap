#!/bin/bash
#
# Launches the iPhone app on a new simulator that has never been paired with a watch, and fails
# if it crashes before sending the channel. TestFlight build 2041 crashed at launch on exactly
# that: WatchConnectivity's contexts are nil only with no watch paired, so paired simulators and
# pair-check never show it.
#
#   launch-check.sh <HalotapPhone.app>
set -euo pipefail

PHONE_APP=$1
PHONE_ID=com.halotap.app
TIMEOUT=${LAUNCH_CHECK_TIMEOUT:-90}
# Both outcomes of the launch-time send log this; a crash in that send logs neither.
SENT="HalotapSync: channel"

read -r RUNTIME DEVICE_TYPE < <(xcrun simctl list runtimes -j | python3 -I -c '
import json, sys
ios = [r for r in json.load(sys.stdin)["runtimes"] if r["platform"] == "iOS" and r["isAvailable"]]
ios.sort(key=lambda r: [int(p) for p in r["version"].split(".")])
for runtime in reversed(ios):
    phones = [d for d in runtime.get("supportedDeviceTypes", []) if d["productFamily"] == "iPhone"]
    if phones:
        print(runtime["identifier"], phones[-1]["identifier"])
        break
')
[ -n "${RUNTIME:-}" ] || { echo "error: no iOS simulator runtime. Install one with: xcodebuild -downloadPlatform iOS" >&2; exit 1; }

# Crash reports newer than this are this run's; earlier runs' sit in the same folder.
STARTED=$(mktemp)
SIM=$(xcrun simctl create halotap-launch-check "$DEVICE_TYPE" "$RUNTIME")
trap 'rm -f "$STARTED"; xcrun simctl shutdown "$SIM" >/dev/null 2>&1 || true; xcrun simctl delete "$SIM" >/dev/null 2>&1 || true' EXIT
echo "note: new unpaired simulator $SIM ($DEVICE_TYPE, $RUNTIME)"

xcrun simctl bootstatus "$SIM" -b >/dev/null
xcrun simctl install "$SIM" "$PHONE_APP"

since=$(date '+%Y-%m-%d %H:%M:%S')
pid=$(xcrun simctl launch "$SIM" "$PHONE_ID" | awk '{print $NF}')
echo "note: launched $PHONE_ID as pid $pid"

crash_report() {
  local report="" waited=0
  # Written a few seconds after the process dies.
  while [ -z "$report" ] && [ "$waited" -lt 30 ]; do
    report=$(find "$HOME/Library/Logs/DiagnosticReports" -name 'HalotapPhone*.ips' -newer "$STARTED" 2>/dev/null | head -1)
    [ -n "$report" ] || { sleep 2; waited=$((waited + 2)); }
  done
  [ -n "$report" ] || { echo "no crash report was written" >&2; return; }
  echo "crash report: $report" >&2
  python3 -I - "$report" >&2 <<'PY' || true
import json, sys
body = json.loads(open(sys.argv[1]).read().split("\n", 1)[1])
exception = body.get("exception", {})
print("exception:", exception.get("type"), exception.get("signal"), body.get("termination", {}).get("indicator", ""))
images = body.get("usedImages", [])
for frame in body["threads"][body.get("faultingThread", 0)].get("frames", [])[:20]:
    image = images[frame["imageIndex"]].get("name", "?") if "imageIndex" in frame else "?"
    print(f"  {image:<20} {frame.get('symbol', '?')}")
PY
}

waited=0
while [ "$waited" -lt "$TIMEOUT" ]; do
  if ! kill -0 "$pid" 2>/dev/null; then
    echo "FAIL: HalotapPhone exited ${waited}s after launch on an iPhone with no paired watch" >&2
    crash_report
    exit 1
  fi
  line=$(xcrun simctl spawn "$SIM" log show --start "$since" --style compact \
           --predicate "process == \"HalotapPhone\" AND eventMessage CONTAINS \"$SENT\"" 2>/dev/null \
           | grep -m1 "$SENT" || true)
  if [ -n "$line" ]; then
    # The send ran, but give a crash right after it a moment to land.
    sleep 3
    kill -0 "$pid" 2>/dev/null || { echo "FAIL: HalotapPhone exited just after sending" >&2; crash_report; exit 1; }
    echo "ok:   ${line#*HalotapSync: }"
    echo "launch-check passed: the iPhone app launched and sent its channel with no watch paired"
    exit 0
  fi
  sleep 3
  waited=$((waited + 3))
done

echo "FAIL: HalotapPhone is running but never logged \"$SENT\" within ${TIMEOUT}s, so the launch-time send never ran" >&2
exit 1
