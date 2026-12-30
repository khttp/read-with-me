#!/usr/bin/env bash
# Builds the debug app, installs it beside the release app, and opens it.
# Usage: scripts/build-and-install-debug.sh [DEVICE_SERIAL]
set -euo pipefail

ROOT="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)"

# adb is often not on PATH, so also look in the SDK this project builds with.
sdk_dir="$(sed -n 's/^sdk\.dir=//p' "$ROOT/local.properties" 2>/dev/null || true)"
ADB="$(command -v adb || true)"
for sdk in "$sdk_dir" "${ANDROID_HOME:-}"; do
    if [[ -z "$ADB" && -n "$sdk" && -x "$sdk/platform-tools/adb" ]]; then
        ADB="$sdk/platform-tools/adb"
    fi
done
if [[ -z "$ADB" ]]; then
    echo "adb was not found. Install Android SDK Platform-Tools." >&2
    exit 1
fi

serial="${1:-}"
if [[ -z "$serial" ]]; then
    devices="$("$ADB" devices | awk 'NR > 1 && $2 == "device" { print $1 }')"
    if [[ -z "$devices" || "$devices" == *$'\n'* ]]; then
        echo "Connect exactly one device, or pass a serial from this list:" >&2
        "$ADB" devices >&2
        exit 1
    fi
    serial="$devices"
fi

"$ROOT/scripts/build-debug-apk.sh"
"$ADB" -s "$serial" install -r "$ROOT/dist/Musamer-debug.apk"
"$ADB" -s "$serial" shell am start -n com.example.musamer.debug/com.example.musamer.MainActivity
