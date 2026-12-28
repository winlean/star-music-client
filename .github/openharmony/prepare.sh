#!/usr/bin/env bash
set -euo pipefail

# Only modify the separate test checkout on a disposable Actions runner.
[[ "${GITHUB_ACTIONS:-}" == true && "${RUNNER_ENVIRONMENT:-}" == github-hosted ]]
app=app/src/ohosMain/kotlin/com/zxhhyj/music
host=app-ohos/src/ohosArm64Main/kotlin/com/zxhhyj/music
cp .github/openharmony/CloudEntry.kt "$host/MainArkUIViewController.kt"
cp .github/openharmony/CloudFlow.kt "$app/"
{
    echo 'package com.zxhhyj.music'
    echo 'import kotlin.io.encoding.Base64'
    printf 'internal fun cloudAudioFixture(): ByteArray = Base64.decode("'
    base64 -w0 app-android/src/androidTest/assets/CloudAlpha.flac
    echo '")'
} > "$app/CloudAudioFixture.kt"
