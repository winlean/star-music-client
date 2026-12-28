#!/usr/bin/env bash
set -euo pipefail
cd "${RUNNER_TEMP:?}"
asset=oniro_emulator_arm64.zip
digest=8f7b373fc3068bb37ab3cc09fa1b2661bee9434503c5e53afba47fcabecafcb3
curl -fsSL --retry 3 --proto '=https' --connect-timeout 30 --max-time 600 \
    "https://github.com/eclipse-oniro4openharmony/device_board_oniro/releases/download/v7.0.7/$asset" -o "$asset"
echo "$digest  $asset" | shasum -a 256 -c -
unzip -q "$asset" -d oniro
unlink "$asset"
test -s oniro/images/Image
# Oniro's headless VNC and serial console must only listen on this runner.
sed -i 's/0\.0\.0\.0:/127.0.0.1:/g' oniro/images/run.sh
echo "$OHOS_BASE_SDK_HOME/toolchains" >> "$GITHUB_PATH"
"$OHOS_BASE_SDK_HOME/toolchains/hdc" -v
