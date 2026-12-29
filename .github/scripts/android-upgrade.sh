#!/usr/bin/env bash
set -euo pipefail
[[ "${GITHUB_ACTIONS:-}" == true && "${ANDROID_SERIAL:-}" == emulator-* ]]
adb="${ANDROID_HOME:?}/platform-tools/adb"
app=com.zxhhyj.music
out=build/android-upgrade
mkdir -p "$out"
run_phase() {
    local phase=$1 marker=$2
    "$adb" shell dumpsys package "$app" | grep 'versionCode=' | tee "$out/$phase-version.txt"
    "$adb" shell am instrument -w -e class "$app.UpgradeInstallationTest" -e upgradePhase "$phase" \
        com.zxhhyj.music.androidhost.test/androidx.test.runner.AndroidJUnitRunner | tee "$out/$phase.txt"
    grep -Fq 'OK (1 test)' "$out/$phase.txt"
    [[ $("$adb" shell run-as "$app" cat files/upgrade-baseline | tr -d '\r') == "$marker" ]]
}
trap '"$adb" logcat -d -t 2000 > "$out/logcat.txt"' EXIT
apk=app-android/build/outputs/apk
"$adb" install -g ".ci/baseline/$apk/debug/app-android-debug.apk"
"$adb" install -t "$apk/androidTest/debug/app-android-debug-androidTest.apk"
run_phase seed seeded
"$adb" shell am force-stop "$app"
"$adb" install -r "$apk/debug/app-android-debug.apk"
run_phase verify verified
echo '2000001 -> 2000002: session, playlist, settings, queue, download and playback verified' | tee "$out/passed.txt"
