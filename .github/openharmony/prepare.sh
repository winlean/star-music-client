#!/usr/bin/env bash
set -euo pipefail

# Only modify the separate test checkout on a disposable Actions runner.
[[ "${GITHUB_ACTIONS:-}" == true && "${HOST_TYPE:-}" == github-hosted ]]
app=app/src/ohosMain/kotlin/com/zxhhyj/music
tests=$(cd "$(dirname "$0")" && pwd)
cp "$tests/../upgrade/UpgradeState.kt" "$app/"
if [[ "$HAP_ROLE" == baseline ]]; then
    cp "$tests/OniroBaseline.kt" "$app/"
else
    cp "$tests"/{CloudFlow,ComposeControls}.kt "$app/"
    cp "$tests/AvSessionProbe.ets" app-ohos/entry/src/main/ets/system/
fi
python3 - "$app" <<'PY'
import base64
import os
from pathlib import Path
import sys

app = Path(sys.argv[1])


def replace_once(relative_path, original, replacement):
    path = app / relative_path if isinstance(relative_path, str) else relative_path
    source = path.read_text()
    if source.count(original) != 1:
        raise SystemExit(f"Expected a single {original} in {path}")
    path.write_text(source.replace(original, replacement))


replace_once("OhosAppRuntime.kt", "StarMusicAppContent()", "OniroTestContent()")
if os.environ["HAP_ROLE"] == "candidate":
    ets = Path("app-ohos/entry/src/main/ets")
    bridge = ets / "system/SystemBridge.ets"
    session_import = "import { avSession } from '@kit.AVSessionKit';"
    replace_once(bridge, session_import, session_import + "\nimport { checkBackground } from './AvSessionProbe';")
    replace_once(bridge, "export class SystemBridge {", """export class SystemBridge {
  testBackground(): void {
    void checkBackground(this.context.filesDir, this.session);
  }""")
    replace_once(ets / "entryability/EntryAbility.ets", "onBackground(): void {",
                 "onBackground(): void {\n    getOrCreateSystemBridge(this.context).testBackground();")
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
