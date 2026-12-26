#!/usr/bin/env bash
set -euo pipefail

mkdir -p screenshots
adb install -r apk/SellReady-1.0.0-debug.apk
adb shell cmd connectivity airplane-mode enable
adb shell settings put secure anr_show_background 0
adb shell input keyevent 82
adb shell am force-stop com.android.launcher3
adb shell am start -W -n com.yournerds.sellready/.MainActivity

label_position() {
    local label="$1"
    adb shell uiautomator dump /sdcard/sellready-window.xml >/dev/null
    adb pull /sdcard/sellready-window.xml "$RUNNER_TEMP/sellready-window.xml" >/dev/null
    python3 - "$RUNNER_TEMP/sellready-window.xml" "$label" <<'PY'
import re
import sys
from xml.etree import ElementTree

for node in ElementTree.parse(sys.argv[1]).iter("node"):
    if sys.argv[2] not in (node.get("text"), node.get("content-desc")):
        continue
    x1, y1, x2, y2 = map(int, re.findall(r"\d+", node.get("bounds")))
    print((x1 + x2) // 2, (y1 + y2) // 2)
    break
else:
    sys.exit("Missing UI label: " + sys.argv[2])
PY
}

wait_label() {
    local label="$1" position
    for attempt in {1..12}; do
        if position="$(label_position "$label" 2>/dev/null)"; then
            printf '%s\n' "$position"
            return
        fi
        if position="$(label_position 'Close app' 2>/dev/null)" &&
                grep -q 'Quickstep' "$RUNNER_TEMP/sellready-window.xml"; then
            # shellcheck disable=SC2086
            adb shell input tap $position
            adb shell am start -W -n com.yournerds.sellready/.MainActivity
        fi
        sleep 2
    done
    echo "Missing UI label after retry: $label" >&2
    return 1
}

tap_label() {
    local position
    position="$(wait_label "$1")"
    # shellcheck disable=SC2086
    adb shell input tap $position
}

# Use an isolated emulator with an empty catalog. No device data is imported.
wait_label Settings >/dev/null
adb exec-out screencap -p > screenshots/01-catalog-empty.png
tap_label Settings
wait_label 'Default currency' >/dev/null
adb exec-out screencap -p > screenshots/02-settings.png
cp apk/commit.txt screenshots/
(cd screenshots && sha256sum ./*.png > SHA256SUMS)
