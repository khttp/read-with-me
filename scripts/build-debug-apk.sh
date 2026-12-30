#!/usr/bin/env bash
# Builds the debug app and copies the APK to dist/.
set -euo pipefail

ROOT="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)"
APK="$ROOT/dist/Musamer-debug.apk"

"$ROOT/gradlew" -p "$ROOT" :app:assembleDebug
mkdir -p "$ROOT/dist"
cp "$ROOT/app/build/outputs/apk/debug/app-debug.apk" "$APK"
echo "Installable APK: $APK"
