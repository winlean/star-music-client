#!/usr/bin/env bash
set -euo pipefail
cd "${RUNNER_TEMP:?}"
asset=openharmony-qemu-arm64-arm64_virt-phone.tar.gz
digest=8845bc4b98548f85e9778890911c2295abdb3cec0ff3c51aa24d27038aeb87c6
curl -fsSL --retry 3 --proto '=https' --connect-timeout 30 --max-time 600 \
    "https://github.com/harmony-contrib/ohos-qemu/releases/download/v20261213/$asset" -o "$asset"
echo "$digest  $asset" | shasum -a 256 -c -
mkdir phone
tar -xzf "$asset" -C phone
unlink "$asset"
df -h .
find phone -name '*.sh' -o -name '*.command'
echo "$OHOS_BASE_SDK_HOME/toolchains" >> "$GITHUB_PATH"
"$OHOS_BASE_SDK_HOME/toolchains/hdc" -v
