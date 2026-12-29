#!/usr/bin/env bash
set -euo pipefail

API_LEVEL="${1:-}"
if [ "$API_LEVEL" = "33" ]; then
  adb shell settings put system font_scale 2.0 || true
fi

./gradlew :app:connectedDebugAndroidTest --stacktrace
