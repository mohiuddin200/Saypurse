#!/usr/bin/env bash
# Build the signed release APK and install it on the phone (keeps data: same key every time).
set -euo pipefail
cd "$(dirname "$0")/.."
source scripts/env.sh
./gradlew assembleRelease -q --console=plain
ADB=/data/android/sdk/platform-tools/adb
SERIAL="${ANDROID_SERIAL:-$($ADB devices | awk 'NR>1 && $2=="device" {print $1; exit}')}"
"$ADB" -s "$SERIAL" install -r app/build/outputs/apk/release/app-release.apk
