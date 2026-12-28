"""Run Star Music on a fresh ARM64 OpenHarmony phone in a GitHub-hosted job."""
import os
import re
import signal
import subprocess
import time
from pathlib import Path

OUT = Path("build/openharmony")
TARGET = "127.0.0.1:15551"
BUNDLE = "com.zxhhyj.music"
HAP = Path("build/harmony/entry-default-unsigned.hap").resolve()
STEPS = (
    "starting", "ready", "login-a", "uploaded", "synced", "played-and-paused",
    "download-verified", "isolated-b", "restored-a", "deleted-and-logged-out", "passed",
)
BRIDGES = (
    "Succeeded in loading the content.", "local media bridge registered",
    "system bridge registered", "iap bridge registered",
)


def hdc(*args, timeout=30):
    # HDC also reports some failures via stdout with exit code zero.
    result = subprocess.run(["hdc", *args], stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                            timeout=timeout, text=True, errors="replace")
    if result.returncode:
        raise RuntimeError(f"hdc {args}: {result.stdout}")
    return result.stdout.strip()


def device(*args, timeout=30):
    return hdc("-t", TARGET, *args, timeout=timeout)


def shell(command, timeout=30):
    return device("shell", command, timeout=timeout)


def wait_for_guest(process):
    deadline = time.monotonic() + 1200
    while time.monotonic() < deadline:
        if process.poll() is not None:
            raise RuntimeError(f"QEMU stopped during boot (exit {process.returncode})")
        try:
            if TARGET not in hdc("list", "targets").split():
                print(hdc("tconn", TARGET, timeout=10))
            else:
                state = shell('uname -m; param get bootevent.account.ready; hidumper -s AccountMgr -a "-os_account_infos"')
                (OUT / "account.log").write_text(state)
                if ("aarch64" in state and re.search(r'ID:\s*100\b', state)
                        and re.search(r'isForeground:\s*(1|true)\b', state)):
                    print(state)
                    print(shell("param get const.product.software.version; param get const.ohos.apiversion"))
                    return
        except (subprocess.TimeoutExpired, RuntimeError) as error:
            print(f"HDC still starting: {error}")
        time.sleep(6)
    raise RuntimeError("OpenHarmony account 100 did not reach the foreground")


def app_pids():
    # During a freeze dump, pidof can include short-lived children with the app's name.
    raw = shell("pidof " + BUNDLE + " || true")
    if not raw:
        return set()
    if not all(field.isdecimal() for field in raw.split()):
        raise RuntimeError(f"Unexpected pidof output: {raw!r}")
    return set(raw.split())


def require_original_process(pid):
    # Never adopt a new PID. A single empty HDC read is inconclusive under heavy TCG load.
    for attempt in range(3):
        current = app_pids()
        if pid in current:
            if len(current) > 1:
                print(f"Original PID {pid} still present alongside {sorted(current - {pid})}")
            return
        print(f"Expected PID {pid}, saw {sorted(current)}")
        if current or attempt == 2:
            raise RuntimeError(f"Star Music exited or restarted (original PID {pid}, now {sorted(current)})")
        time.sleep(2)


def screenshot(name):
    path = OUT / (name + ".jpeg")
    remote = "/data/local/tmp/" + path.name
    if path.exists():
        path.unlink()
    print(shell("snapshot_display -f " + remote, timeout=60))
    print(device("file", "recv", remote, str(path.resolve())))
    if not path.is_file() or not path.read_bytes().startswith(b"\xff\xd8\xff"):
        raise RuntimeError(f"Missing device screenshot: {name}")
    return path


def check_navigation(pid):
    # The phone profile is fixed at 540 x 960. Check rendered text independently
    # of the ArkUI accessibility tree, which can expose only a Compose surface.
    library = {"albums", "artists", "playlists", "songs"}
    more = {"account", "downloads", "playback", "personalization", "audio", "miscellaneous", "about"}
    for page, tab_x, labels in [("library", None, library), ("more", 405, more), ("return", 135, library)]:
        if tab_x is not None:
            print(shell(f"uitest uiInput click {tab_x} 910", timeout=90))
        deadline = time.monotonic() + 90
        while time.monotonic() < deadline:
            time.sleep(4)
            path = screenshot(page)
            text = subprocess.check_output(
                ["tesseract", str(path), "stdout", "-l", "eng", "--psm", "11"], text=True, timeout=20,
            )
            (OUT / f"{page}.txt").write_text(text)
            require_original_process(pid)
            found = labels.intersection(re.findall("[a-z]+", text.lower()))
            if len(found) >= 2:
                print(f"{page}: {sorted(found)}")
                break
        else:
            raise RuntimeError(f"Did not see the expected {page} controls")


def launch():
    forward = device("rport", "tcp:18081", "tcp:18081")
    if "OK" not in forward:
        raise RuntimeError(f"Failed to forward the test API: {forward}")
    install = device("install", str(HAP), timeout=240)
    (OUT / "install.log").write_text(install)
    if "install bundle successfully" not in install:
        raise RuntimeError(f"Failed installing the test HAP: {install}")
    print(install)
    # On TCG the user can be active long before SceneBoard can handle a launch.
    deadline = time.monotonic() + 300
    while time.monotonic() < deadline:
        if shell("param get init.sceneboard.finish").strip() == "true":
            break
        time.sleep(5)
    else:
        raise RuntimeError("SceneBoard never finished starting")
    for attempt in range(3):
        print(shell("power-shell wakeup; power-shell timeout -o 1800000"))
        if attempt:
            print(shell("uitest uiInput swipe 270 830 270 120 1000", timeout=90))
        time.sleep(10)
        start = shell("aa start -a EntryAbility -b " + BUNDLE, timeout=120)
        print(start)
        if "10106102" not in start:
            break
    if "start ability successfully" not in start.lower():
        raise RuntimeError(f"Could not launch EntryAbility: {start}")
    deadline = time.monotonic() + 240
    pid = None
    while time.monotonic() < deadline:
        if pid is None:
            candidates = app_pids()
            if len(candidates) != 1:
                time.sleep(3)
                continue
            pid, = candidates
            print(f"Tracking Star Music PID {pid}")
        else:
            require_original_process(pid)
        logs = shell("hilog -x -P " + pid, timeout=60)
        (OUT / "app.log").write_text(logs)
        if "Compose controller creation failed" in logs or "Exception creating compose controller" in logs:
            raise RuntimeError("Compose initialization failed")
        if all(marker in logs for marker in BRIDGES):
            print(f"Star Music opened with all three bridges (PID {pid})")
            return pid
        time.sleep(5)
    raise RuntimeError("Startup incomplete")


def check_flow(pid):
    deadline = time.monotonic() + 600
    previous = ""
    while time.monotonic() < deadline:
        report = shell(f"cat /data/app/el2/100/base/{BUNDLE}/files/cloud-flow.txt")
        if report != previous:
            (OUT / "cloud-flow.txt").write_text(report)
            print(report)
            previous = report
        require_original_process(pid)
        if tuple(report.splitlines()) == STEPS:
            check_navigation(pid)
            with open(os.environ["GITHUB_STEP_SUMMARY"], "a") as summary:
                print("### OpenHarmony ARM64 · Star Music", file=summary)
                for step in STEPS:
                    print(f"- {step}", file=summary)
                print("- UiTest · Library → More → Library", file=summary)
            return
        if "failed " in report:
            raise RuntimeError("Cloud test failed")
        time.sleep(5)
    raise RuntimeError("Incomplete cloud flow")


def diagnostics():
    try:
        if TARGET in hdc("list", "targets"):
            (OUT / "hilog.txt").write_text(shell("hilog -x | tail -12000", timeout=90))
            (OUT / "faults.txt").write_text(shell(
                "ls -l /data/log/faultlog/faultlogger; head -100 /data/log/faultlog/faultlogger/*zxhhyj* 2>/dev/null || true"
            ))
            (OUT / "abilities.txt").write_text(shell("aa dump -a; ls -l /data/log/faultlog/faultlogger"))
            screenshot("failure")
    except (OSError, RuntimeError, subprocess.TimeoutExpired) as error:
        print(f"Device diagnostics unavailable: {error}")


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    launcher, = (Path(os.environ["RUNNER_TEMP"]) / "phone").rglob("launch/linux.sh")
    command = ["bash", str(launcher), "--headless", "--accel", "tcg", "--hdc-port", TARGET.split(":")[1],
               "--audio", "none", "--allow-unsigned-hap", "--lang", "en", "-r", "540x960", "-s", "4", "-m", "4096"]
    with (OUT / "qemu.log").open("w") as log:
        process = subprocess.Popen(command, stdin=subprocess.DEVNULL, stdout=log,
                                   stderr=subprocess.STDOUT, start_new_session=True)
    try:
        print(hdc("start", timeout=60))
        wait_for_guest(process)
        pid = launch()
        check_flow(pid)
    except Exception:
        diagnostics()
        raise
    finally:
        if process.poll() is None:
            os.killpg(process.pid, signal.SIGTERM)
            try:
                process.wait(timeout=10)
            except subprocess.TimeoutExpired:
                os.killpg(process.pid, signal.SIGKILL)
                process.wait()


if __name__ == "__main__":
    main()
