#!/usr/bin/env bash
set -euo pipefail

# Pin the combined Linux archive, not the checksum served alongside it.
version=26.0.1.450
sha256=cd9903e97e8bb5326814799b8616d44aa8fd783ed7d4e1680ae2777c93666327
work=$(mktemp -d "${RUNNER_TEMP:?}/ohos.XXXXXXXX")
archive=ohos-sdk-linux-amd64.tar.gz
for part in aa ab; do
    curl --fail --show-error --silent --location --retry 3 --proto '=https' \
        --connect-timeout 30 --max-time 600 -o "$work/$part" \
        "https://github.com/ErBWs/ohos-sdk/releases/download/$version/$archive.$part"
done
cat "$work/aa" "$work/ab" | sha256sum --check <(echo "$sha256  -")
cat "$work/aa" "$work/ab" | tar -xzf - --no-same-owner -C "$work" --exclude='command-line-tools/emulator'
unlink "$work/aa"
unlink "$work/ab"

export DEVECO_HOME="$work/command-line-tools"
export DEVECO_SDK_HOME="$DEVECO_HOME/sdk"
export OHOS_SDK_HOME="$DEVECO_SDK_HOME/default/openharmony"
export OHOS_NDK="$OHOS_SDK_HOME/native"
export NODE_HOME="$DEVECO_HOME/tool/node"
export PATH="$DEVECO_HOME/bin:$NODE_HOME/bin:$OHOS_SDK_HOME/toolchains:$OHOS_NDK/build-tools/cmake/bin:$PATH"
export LD_LIBRARY_PATH="$DEVECO_SDK_HOME/default/hms/toolchains/lib:$OHOS_SDK_HOME/previewer/common/bin:${LD_LIBRARY_PATH:-}"
export OHOS_JOBS="${GRADLE_MAX_WORKERS:-4}"

node .github/scripts/strip-signing.mjs app-ohos/build-profile.json5
(
    cd app-ohos
    ohpm install --all
    hvigorw assembleHap --mode module -p product=default -p module=entry@default -p buildMode=debug --no-daemon
)
mkdir -p build/harmony
cp app-ohos/entry/build/default/outputs/default/entry-default-unsigned.hap build/harmony/
(cd build/harmony && sha256sum entry-default-unsigned.hap > SHA256SUMS)
