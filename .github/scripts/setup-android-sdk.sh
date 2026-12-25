#!/usr/bin/env bash
set -euo pipefail

sdk_home="${GRADLE_USER_HOME:-$HOME/.gradle}/caches/star-music-client/android-sdk"
mkdir -p "$sdk_home"
sdkmanager="$sdk_home/cmdline-tools/latest/bin/sdkmanager"

if [[ ! -x "$sdkmanager" ]]; then
    scratch=$(mktemp -d /tmp/client-android.XXXXXXXX)
    trap 'rm -rf -- "$scratch"' EXIT
    archive="$scratch/commandlinetools.zip"
    tools_sha1="004febf4fc1c08a429c3a8bb9811ce5b48c69652"
    curl --fail --silent --show-error --retry 3 --connect-timeout 30 --max-time 600 --proto '=https' \
        --output "$archive" "https://dl.google.com/android/repository/commandlinetools-linux-17093898_latest.zip"
    printf '%s  %s\n' "$tools_sha1" "$archive" | sha1sum --check --strict
    rm -rf -- "$sdk_home/cmdline-tools/latest"
    mkdir -p "$sdk_home/cmdline-tools"
    unzip -q "$archive" -d "$sdk_home/cmdline-tools"
    mv -- "$sdk_home/cmdline-tools/cmdline-tools" "$sdk_home/cmdline-tools/latest"
fi

ndk_version="28.2.13676358"
cmake_version="3.22.1"
if [[ ! -s "$sdk_home/platforms/android-37.0/android.jar" || \
    ! -x "$sdk_home/build-tools/37.0.0/aapt2" || \
    ! -x "$sdk_home/ndk/$ndk_version/toolchains/llvm/prebuilt/linux-x86_64/bin/clang" || \
    ! -x "$sdk_home/cmake/$cmake_version/bin/cmake" ]]; then
    (set +o pipefail; yes | "$sdkmanager" --sdk_root="$sdk_home" --licenses >/dev/null || true)
    "$sdkmanager" --sdk_root="$sdk_home" --install \
        'platform-tools' 'platforms;android-37.0' 'build-tools;37.0.0' \
        "ndk;$ndk_version" "cmake;$cmake_version"
fi

if [[ -n "${GITHUB_ENV:-}" ]]; then
    echo "ANDROID_HOME=$sdk_home" >> "$GITHUB_ENV"
    echo "ANDROID_SDK_ROOT=$sdk_home" >> "$GITHUB_ENV"
    echo "ANDROID_NDK_HOME=$sdk_home/ndk/$ndk_version" >> "$GITHUB_ENV"
fi
printf 'Android SDK ready at %s\n' "$sdk_home"
