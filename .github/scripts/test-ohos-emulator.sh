#!/usr/bin/env bash
set -euo pipefail

hap=app-ohos/entry/build/default/outputs/default/entry-default-signed.hap
[[ -s "$hap" ]] || { echo "Missing $hap" >&2; exit 1; }
out="$PWD/build/ohos-emulator"
mkdir -p "$out"
name="StarCI$(uuidgen | cut -c 1-8)"
port=15551
target="127.0.0.1:$port"
bundle=com.zxhhyj.music

# Never fall back to an attached phone or to a developer's existing emulator.
device() { hdc -t "$target" "$@"; }

Emulator -create "$name" -deviceType phone -osVersion "${OHOS_EMULATOR_IMAGE:?Set the installed phone image version}" -hotBoot false
trap 'Emulator -stop "$name" || true; Emulator -delete "$name" -force' EXIT
Emulator -start "$name" -noWindow -bootMode coldboot -hdcPort "$port" >"$out/emulator.log" 2>&1 &

deadline=$((SECONDS + 240))
until [[ "$(device shell param get bootevent.boot.completed 2>/dev/null | tr -d '\r')" == true ]]; do
    if (( SECONDS >= deadline )); then
        echo "HarmonyOS boot timed out" >&2
        tail -30 "$out/emulator.log"
        exit 1
    fi
    hdc tconn "$target" >/dev/null 2>&1 || true
    sleep 2
done
[[ "$(device shell param get ohos.qemu.hvd.name | tr -d '\r')" == "$name" ]] || {
    echo "Unexpected emulator on $target" >&2
    exit 1
}

device install "$hap" | tee "$out/install.log"
grep -Fq 'install bundle successfully' "$out/install.log"
device shell aa start -a EntryAbility -b "$bundle" | tee "$out/launch.log"

# Check the callbacks from EntryAbility and Index, including the native bridges.
deadline=$((SECONDS + 60))
while (( SECONDS < deadline )); do
    pid=$(device shell pidof "$bundle" | tr -d '\r' || true)
    if [[ "$pid" =~ ^[0-9]+$ ]]; then
        device shell hilog -x -P "$pid" > "$out/hilog.txt"
        if grep -Ei 'Compose controller creation failed|Exception creating compose controller' "$out/hilog.txt"; then
            exit 1
        fi
        if grep -Fq 'Succeeded in loading the content.' "$out/hilog.txt" &&
           grep -Fq 'local media bridge registered' "$out/hilog.txt" &&
           grep -Fq 'system bridge registered' "$out/hilog.txt"; then
            sleep 3
            if [[ "$(device shell pidof "$bundle" | tr -d '\r')" != "$pid" ]]; then
                echo "Star Music exited or restarted after loading" >&2
                exit 1
            fi
            Emulator -instance "$name" -screenshot -screenshotPath "$out"
            echo "Star Music loaded and registered the media and system bridges"
            exit 0
        fi
    fi
    sleep 2
done
echo "Star Music failed to complete startup" >&2
exit 1
