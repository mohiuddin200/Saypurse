#!/usr/bin/env bash
# Build the signed release App Bundle for Google Play.
set -euo pipefail
cd "$(dirname "$0")/.."
source scripts/env.sh
./gradlew bundleRelease -q --console=plain
echo "app/build/outputs/bundle/release/app-release.aab"
