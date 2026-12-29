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
if [[ "${STAR_WEB_SYNC:-false}" == true ]]; then
  "$adb" reverse tcp:18081 "tcp:${STAR_TEST_PROXY_PORT:?}"
else
  "$adb" reverse tcp:18081 tcp:18081
fi
trap '"$adb" reverse --remove tcp:18081' EXIT
args=()
if [[ "${STAR_UPGRADE_TEST:-}" == true && "${GITHUB_ACTIONS:-}" == true ]]; then
  export APP_VERSION_CODE=2000002
  cp .github/upgrade/*.kt app-android/src/androidTest/kotlin/com/zxhhyj/music/
  args+=(-Pandroid.testInstrumentationRunnerArguments.notClass=com.zxhhyj.music.UpgradeInstallationTest
         -Pandroid.testInstrumentationRunnerArguments.backgroundPlayback=true)
  "$adb" shell locksettings set-disabled false
fi
./gradlew --no-daemon --console=plain --no-parallel --continue \
  --max-workers="${GRADLE_MAX_WORKERS:-2}" -Pandroid.testInstrumentationRunnerArguments.cloudUi=true \
  -Pandroid.testInstrumentationRunnerArguments.webSync="${STAR_WEB_SYNC:-false}" \
  "${args[@]}" \
  :app-android:assembleDebug :core:data:connectedAndroidDeviceTest :app:connectedAndroidDeviceTest \
  :app-android:connectedDebugAndroidTest

if [[ "${STAR_UPGRADE_TEST:-}" == true && "${GITHUB_ACTIONS:-}" == true ]]; then
  bash .github/scripts/android-upgrade.sh
fi
