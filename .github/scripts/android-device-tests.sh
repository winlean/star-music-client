#!/usr/bin/env bash
set -euo pipefail
adb="${ANDROID_HOME:?}/platform-tools/adb"
serial=$("$adb" get-serialno)
if [[ "$serial" != emulator-* ]]; then
  echo "Select a dedicated emulator with ANDROID_SERIAL before running cloud UI tests." >&2
  exit 1
fi
export ANDROID_SERIAL="$serial"
curl -fsS --max-time 5 http://127.0.0.1:18081/api/health
"$adb" reverse tcp:18081 tcp:18081
trap '"$adb" reverse --remove tcp:18081' EXIT
./gradlew --no-daemon --console=plain --no-parallel --continue \
  --max-workers="${GRADLE_MAX_WORKERS:-2}" -Pandroid.testInstrumentationRunnerArguments.cloudUi=true \
  -Pandroid.testInstrumentationRunnerArguments.webSync="${STAR_WEB_SYNC:-false}" \
  :app-android:assembleDebug :core:data:connectedAndroidDeviceTest :app:connectedAndroidDeviceTest \
  :app-android:connectedDebugAndroidTest
