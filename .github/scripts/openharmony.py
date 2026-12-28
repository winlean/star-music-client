"""Start a disposable OpenHarmony phone and validate the CI HAP."""
import os
import re
import subprocess
import sys
import time
from pathlib import Path

out = Path("build/openharmony")
out.mkdir(parents=True, exist_ok=True)
target = "127.0.0.1:15551"
bundle = "com.zxhhyj.music"
hap = Path("build/harmony/entry-default-unsigned.hap").resolve()


def hdc(*args, timeout=30):
    try:
        return subprocess.run(["hdc", *args], stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                              timeout=timeout, text=True, errors="replace").stdout.strip()
    except subprocess.TimeoutExpired:
        print("HDC timeout", args)
        return ""


def shell(command, timeout=30):
    return hdc("-t", target, "shell", command, timeout=timeout)


def boot():
    directory = Path(os.environ["RUNNER_TEMP"]) / "phone"
    launcher, = directory.rglob("launch/" + ("macos.command" if sys.platform == "darwin" else "linux.sh"))
    with (out / "qemu.log").open("w") as log:
        process = subprocess.Popen(["bash", str(launcher), "--headless", "--accel", "tcg",
                                    "--hdc-port", "15551", "--audio", "none", "--allow-unsigned-hap",
                                    "--lang", "en", "-r", "540x960", "-s", "4", "-m", "4096"],
                                   stdin=subprocess.DEVNULL, stdout=log, stderr=subprocess.STDOUT,
                                   start_new_session=True)
    print("Started", launcher, "pid", process.pid)
    print(hdc("start"))
    deadline = time.monotonic() + 1200
    while time.monotonic() < deadline:
        if process.poll() is not None:
            raise RuntimeError(f"QEMU exited with {process.returncode}")
        if target not in hdc("list", "targets"):
            print(hdc("tconn", target, timeout=10))
        else:
            state = shell('uname -m; param get bootevent.account.ready; hidumper -s AccountMgr -a "-os_account_infos"')
            (out / "account.log").write_text(state)
            print(state[:500])
            if ("aarch64" in state and re.search(r'ID:\s*100\b', state) and
                    re.search(r'isForeground:\s*(1|true)\b', state)):
                print(shell("param get const.product.software.version; param get const.ohos.apiversion"))
                return
        time.sleep(6)
    raise RuntimeError("OpenHarmony account 100 did not reach the foreground")


def capture():
    print(shell("snapshot_display -f /data/local/tmp/star.png", timeout=60))
    print(hdc("-t", target, "file", "recv", "/data/local/tmp/star.png", str(out.resolve() / "star.png")))


def launch():
    print(shell("uname -a; param get bootevent.boot.completed; param get ohos.boot.qemu.allow_unsigned_hap"))
    install = hdc("-t", target, "install", str(hap), timeout=240)
    print(install)
    (out / "install.log").write_text(install)
    if "install bundle successfully" not in install:
        raise RuntimeError("HAP installation failed")
    print(shell("aa start -a EntryAbility -b " + bundle, timeout=90))
    deadline = time.monotonic() + 240
    first_pid = None
    while time.monotonic() < deadline:
        pid = shell("pidof " + bundle)
        print("Star Music pid", pid)
        if not pid.isdecimal():
            if first_pid:
                raise RuntimeError("Star Music exited")
        else:
            first_pid = first_pid or pid
            logs = shell("hilog -x -P " + pid)
            (out / "app.log").write_text(logs)
            if all(s in logs for s in ("Succeeded in loading the content.", "local media bridge registered",
                                       "system bridge registered", "iap bridge registered")):
                time.sleep(15)
                capture()
                if shell("pidof " + bundle) != first_pid or not (out / "star.png").is_file():
                    raise RuntimeError("Star Music crashed or screenshot missing")
                print("Star Music opened and registered all bridges")
                return first_pid
        time.sleep(5)
    raise RuntimeError("Startup incomplete")


def cloud():
    forward = hdc("-t", target, "rport", "tcp:18081", "tcp:18081")
    print(forward)
    if "OK" not in forward:
        raise RuntimeError("HDC could not connect the guest to the test API")
    pid = launch()
    expected = ["starting", "ready", "login-a", "uploaded", "synced", "played-and-paused",
                "download-verified", "isolated-b", "restored-a", "deleted-and-logged-out", "passed"]
    deadline = time.monotonic() + 600
    while time.monotonic() < deadline:
        report = shell(f"cat /data/app/el2/100/base/{bundle}/files/cloud-flow.txt")
        (out / "cloud-flow.txt").write_text(report)
        print(report)
        if shell("pidof " + bundle) != pid:
            raise RuntimeError("Application quit or restarted")
        if report.splitlines() == expected:
            print("Cloud flow passed")
            return
        if "failed " in report:
            raise RuntimeError("Cloud test failed")
        time.sleep(5)
    raise RuntimeError("Incomplete cloud flow")


try:
    {"boot": boot, "launch": launch, "cloud": cloud}[sys.argv[1]]()
except Exception:
    print((out / "qemu.log").read_text(errors="replace")[-1800:])
    if target in hdc("list", "targets"):
        (out / "hilog.txt").write_text(shell("hilog -x | tail -8000", timeout=60))
        print(shell("ls -l /data/log/faultlog/faultlogger; aa dump -a | head -80"))
        capture()
    raise
