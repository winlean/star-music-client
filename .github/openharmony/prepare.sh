#!/usr/bin/env bash
set -euo pipefail

# Only modify the separate test checkout on a disposable Actions runner.
[[ "${GITHUB_ACTIONS:-}" == true && "${HOST_TYPE:-}" == github-hosted ]]
app=app/src/ohosMain/kotlin/com/zxhhyj/music
cp .github/openharmony/{CloudFlow,ComposeControls}.kt "$app/"
python3 - "$app" <<'PY'
import base64
from pathlib import Path
import sys

app = Path(sys.argv[1])


def replace_once(relative_path, original, replacement):
    path = app / relative_path
    source = path.read_text()
    if source.count(original) != 1:
        raise SystemExit(f"Expected a single {original} in {path}")
    path.write_text(source.replace(original, replacement))


replace_once("OhosAppRuntime.kt", "StarMusicAppContent()", "OniroTestContent()")
replace_once("ui/feature/PlatformContributions.ohos.kt",
             "OhosCloudUploadPicker.pickSingleAudio(CLOUD_UPLOAD_SUFFIXES)",
             "com.zxhhyj.music.pickCloudFixture()")

with (app / "CloudAudioFixture.kt").open("w") as output:
    print("package com.zxhhyj.music\nimport kotlin.io.encoding.Base64", file=output)
    print("internal fun cloudAudioFixture(name: String): ByteArray = when (name) {", file=output)
    for name in ("CloudAlpha", "CloudBeta"):
        audio = Path(f"app-android/src/androidTest/assets/{name}.flac").read_bytes()
        print(f'    "{name}" -> Base64.decode("{base64.b64encode(audio).decode()}")', file=output)
    print('    else -> error("Unknown test track")\n}', file=output)
PY
