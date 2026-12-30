"""Check the final HAP from Hvigor without installing it on a device."""

import json
import subprocess
import sys
from pathlib import Path
from tempfile import TemporaryDirectory
from zipfile import ZipFile


def require(condition, message):
    if not condition:
        raise SystemExit(message)


def symbols(library, *, imports):
    output = subprocess.check_output(["readelf", "-W", "--dyn-syms", library], text=True)
    names = set()
    for line in output.splitlines():
        fields = line.split()
        if len(fields) >= 8 and fields[4] == "GLOBAL" and (fields[6] == "UND") == imports:
            names.add(fields[7].split("@")[0])
    return names


def verify(path):
    with ZipFile(path) as hap, TemporaryDirectory() as tmp:
        corrupt = hap.testzip()
        require(corrupt is None, f"Corrupt HAP entry: {corrupt}")
        manifest = json.loads(hap.read("module.json"))
        require(manifest["app"]["bundleName"] == "com.zxhhyj.music", "Unexpected bundle")
        module = manifest["module"]
        require(module["mainElement"] == "EntryAbility", "Missing EntryAbility")
        for name in ("ets/modules.abc", "resources.index"):
            require(hap.getinfo(name).file_size, f"Empty {name}")
        require(any(item.filename.startswith("resources/rawfile/composeResources/") and item.file_size
                    for item in hap.infolist()), "Missing Compose resources")

        for name in ("libentry.so", "libkn.so"):
            library = Path(tmp) / name
            library.write_bytes(hap.read(f"libs/arm64-v8a/{name}"))
            header = subprocess.check_output(["readelf", "-hW", library], text=True)
            require("AArch64" in header and "ELF64" in header, f"Wrong ABI for {name}")
        expected = {
            "MainArkUIViewController", "StarMediaBridgeReady", "StarMediaPickResult",
            "StarSystemBridgeReady", "StarSpatialAudioStatus", "StarMediaSessionCommand", "StarFlushPendingWrites",
            "StarOpenExternalUri", "StarIapBridgeReady", "StarIapResult",
        }
        imports = symbols(Path(tmp) / "libentry.so", imports=True)
        exports = symbols(Path(tmp) / "libkn.so", imports=False)
        missing = expected - (imports & exports)
        require(not missing, f"Unresolved native bridges: {sorted(missing)}")
        print(f"Verified {path}: EntryAbility, ArkTS, resources, ARM64 and {len(expected)} native bridges")


if __name__ == "__main__":
    verify(sys.argv[1])
