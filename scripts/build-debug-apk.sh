#!/usr/bin/env bash
set -euo pipefail

PROJECT_ROOT="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)"
BUILT_APK="$PROJECT_ROOT/app/build/outputs/apk/debug/app-debug.apk"
DOWNLOAD_APK="$PROJECT_ROOT/dist/CollaborativeReading-v01.apk"

"$PROJECT_ROOT/gradlew" -p "$PROJECT_ROOT" :app:assembleDebug

if [[ ! -f "$BUILT_APK" ]]; then
    echo "Build finished without producing $BUILT_APK" >&2
    exit 1
fi

mkdir -p "$PROJECT_ROOT/dist"
cp "$BUILT_APK" "$DOWNLOAD_APK"
echo "Installable APK: $DOWNLOAD_APK"
