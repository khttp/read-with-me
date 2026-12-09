#!/usr/bin/env bash
set -euo pipefail

PROJECT_ROOT="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)"
APK_PATH="$PROJECT_ROOT/app/build/outputs/apk/debug/app-debug.apk"

if ! command -v adb >/dev/null 2>&1; then
    echo "adb was not found. Install Android SDK Platform-Tools and add adb to PATH." >&2
    exit 1
fi

"$PROJECT_ROOT/gradlew" -p "$PROJECT_ROOT" :app:assembleDebug

if [[ ! -f "$APK_PATH" ]]; then
    echo "Build finished without producing $APK_PATH" >&2
    exit 1
fi

if [[ $# -gt 0 ]]; then
    DEVICE_SERIAL="$1"
else
    mapfile -t CONNECTED_DEVICES < <(adb devices | awk 'NR > 1 && $2 == "device" { print $1 }')
    if [[ ${#CONNECTED_DEVICES[@]} -ne 1 ]]; then
        echo "Connect exactly one authorized device, or pass a device serial." >&2
        echo "Connected devices:" >&2
        adb devices >&2
        exit 1
    fi
    DEVICE_SERIAL="${CONNECTED_DEVICES[0]}"
fi

adb -s "$DEVICE_SERIAL" install -r "$APK_PATH"
echo "Installed on $DEVICE_SERIAL. APK: $APK_PATH"
