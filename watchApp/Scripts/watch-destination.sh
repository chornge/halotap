#!/bin/bash
#
# Prints the UDID of the newest watchOS simulator to build and test against, or with iOS as the
# second argument, the newest iPhone simulator.
#
# xcodebuild -showdestinations is the authority on what xcodebuild accepts, but it
# intermittently reports nothing (often right after xcodegen regenerates the project), so it is
# retried and then falls back to simctl's JSON. Not simctl's text output: it groups devices by
# runtime, and a misread id makes xcodebuild silently fall back to an iPhone destination.
#
# Newest runtime in both paths: older installed runtimes can be below the deployment target.
set -uo pipefail

cd "$(dirname "$0")/.."

SCHEME="${1:-Halotap}"
PLATFORM="${2:-watchOS}"

from_xcodebuild() {
  xcodebuild -project watchApp.xcodeproj -scheme "$SCHEME" -showdestinations 2>/dev/null \
    | tr -d '{}' \
    | awk -F', *' -v platform="$PLATFORM" '
        index($0, "platform:" platform " Simulator") && !/placeholder/ {
          os = ""; id = ""; name = ""
          for (i = 1; i <= NF; i++) {
            if ($i ~ /^OS:/) os = substr($i, 4)
            if ($i ~ /^id:/) id = substr($i, 4)
            if ($i ~ /^name:/) name = substr($i, 6)
          }
          # An iOS scheme also lists iPads, which cannot pair with a watch.
          if (platform == "iOS" && name !~ /^iPhone/) next
          if (os != "" && id != "") print os, id
        }' \
    | sort -V \
    | tail -1 \
    | awk '{print $2}'
}

from_simctl() {
  xcrun simctl list devices available --json 2>/dev/null | python3 -c '
import json, re, sys

platform = sys.argv[1]
try:
    runtimes = json.load(sys.stdin)["devices"]
except Exception:
    sys.exit(0)

best = None
for runtime, devices in runtimes.items():
    match = re.search(platform + r"-(\d+)-(\d+)", runtime)
    if not match:
        continue
    version = (int(match.group(1)), int(match.group(2)))
    for device in devices:
        # An unavailable device is listed but cannot be built against.
        if not device.get("isAvailable"):
            continue
        # An iOS runtime also lists iPads, which cannot pair with a watch.
        if platform == "iOS" and "iPhone" not in device.get("deviceTypeIdentifier", ""):
            continue
        if best is None or version > best[0]:
            best = (version, device["udid"])

print(best[1] if best else "")
' "$PLATFORM"
}

for attempt in 1 2 3 4; do
  found=$(from_xcodebuild)
  if [ -n "$found" ]; then
    printf '%s\n' "$found"
    exit 0
  fi
  [ "$attempt" -lt 4 ] && sleep "$attempt"
done

echo "watch-destination.sh: xcodebuild reported no destination; falling back to simctl" >&2
found=$(from_simctl)
if [ -n "$found" ]; then
  printf '%s\n' "$found"
  exit 0
fi

echo "watch-destination.sh: no $PLATFORM simulator found by xcodebuild or simctl" >&2
exit 1
