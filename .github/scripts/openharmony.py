"""Run Star Music on a fresh Eclipse Oniro ARM64 phone in a GitHub-hosted job."""
import os
import re
import signal
import subprocess
import time
from pathlib import Path

OUT = Path("build/openharmony")
TARGET = "127.0.0.1:15551"
BUNDLE = "com.zxhhyj.music"
BASELINE = Path("build/baseline/entry-default-unsigned.hap").resolve()
HAP = Path("build/harmony/entry-default-unsigned.hap").resolve()
FILES = f"/data/app/el2/100/base/{BUNDLE}/files"
STEPS = (
    "starting", "upgrade-verified", "screen-library", "screen-more", "login-a", "uploaded-CloudAlpha", "uploaded-CloudBeta",
    "screen-return", "playing", "next-track", "paused", "download-verified", "isolated-b", "restored-a",
    "background", "foreground-verified", "deleted-and-logged-out", "passed",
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


def guest_ready(state):
    # Oniro's param get can pad the boot flag with a trailing space.
    lines = [line.strip() for line in state.splitlines() if line.strip()]
    if lines[:2] != ["aarch64", "true"]:
        return False
    accounts = re.split(r"(?m)^ID:\s*", "\n".join(lines[2:]))[1:]
    return any(account.splitlines()[:1] == ["100"] and
               re.search(r"(?m)^isForeground:\s*(1|true)$", account) for account in accounts)


def wait_for_guest(process):
    deadline = time.monotonic() + 1200
    while time.monotonic() < deadline:
        if process.poll() is not None:
            raise RuntimeError(f"QEMU stopped during boot (exit {process.returncode})")
        try:
            if TARGET not in hdc("list", "targets").split():
                print(hdc("tconn", TARGET, timeout=10))
            else:
                state = shell('uname -m; param get bootevent.boot.completed; hidumper -s AccountMgr -a "-os_account_infos"')
                (OUT / "account.log").write_text(state)
                if guest_ready(state):
                    print(state)
                    print(shell("param get const.product.software.version; param get const.ohos.apiversion"))
                    return
        except (subprocess.TimeoutExpired, RuntimeError) as error:
            print(f"HDC still starting: {error}")
        time.sleep(6)
    raise RuntimeError("Oniro failed to boot into account 100")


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


def install(hap, version, replace=False):
    args = ["install", "-r"] if replace else ["install"]
    result = device(*args, str(hap), timeout=240)
    info = shell("bm dump -n " + BUNDLE, timeout=60)
    (OUT / f"install-{version}.log").write_text(result + "\n" + info)
    if "install bundle successfully" not in result:
        raise RuntimeError(f"Failed installing {version}: {result}")
    if not re.search(rf'"versionCode"\s*:\s*{version}\b', info):
        raise RuntimeError(f"Could not confirm installed version {version}")
    print(f"Installed {version} (replace={replace})")


def start_ability():
    # Oniro dismisses the keyguard automatically, sometimes well after boot.
    deadline = time.monotonic() + 480
    while time.monotonic() < deadline:
        print(shell("power-shell wakeup; power-shell timeout -o 1800000"))
        start = shell("aa start -a EntryAbility -b " + BUNDLE, timeout=120)
        print(start)
        if "10106102" not in start:
            break
        time.sleep(5)
    else:
        raise RuntimeError("Oniro keyguard did not unlock")
    if "start ability successfully" not in start.lower():
        raise RuntimeError(f"Could not launch EntryAbility: {start}")


def launch(label):
    start_ability()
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
        (OUT / f"{label}.log").write_text(logs)
        if "Compose controller creation failed" in logs or "Exception creating compose controller" in logs:
            raise RuntimeError("Compose initialization failed")
        if all(marker in logs for marker in BRIDGES):
            print(f"Star Music opened with all three bridges (PID {pid})")
            return pid
        time.sleep(5)
    raise RuntimeError("Startup incomplete")


def await_report(pid, name, success, timeout):
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        require_original_process(pid)
        report = shell(f"if test -f {FILES}/{name}; then cat {FILES}/{name}; fi")
        if report:
            (OUT / name).write_text(report)
            if "failed " in report:
                raise RuntimeError(report)
            if report.splitlines()[-1] == success:
                print(report)
                return report
        time.sleep(2)
    raise RuntimeError(f"Timed out waiting for {name}")


def upgrade():
    forward = device("rport", "tcp:18081", "tcp:18081")
    if "OK" not in forward:
        raise RuntimeError(f"Failed to forward the test API: {forward}")
    install(BASELINE, 2000001)
    original = launch("baseline")
    await_report(original, "upgrade-seed.txt", "seeded", 300)
    print(shell("aa force-stop " + BUNDLE))
    install(HAP, 2000002, replace=True)
    pid = launch("app")
    if pid == original or shell(f"cat {FILES}/upgrade-seed.txt") != "seeded":
        raise RuntimeError("Missing cold start or lost app files after update")
    return pid


def check_media_report(report):
    lines = report.splitlines()
    screen = re.fullmatch(r"screen-off (CloudAlpha|CloudBeta) (\d+)->(\d+) locked=(true|false)",
                          lines[1]) if len(lines) >= 2 else None
    if not screen or int(screen[3]) - int(screen[2]) < 3000:
        raise RuntimeError("Missing screen-off playback progress")
    first = screen[1]
    other = "CloudBeta" if first == "CloudAlpha" else "CloudAlpha"
    expected = ["background", lines[1], "paused", "resumed", f"next {other}",
                "seeked", f"auto-next {first}", "passed"]
    if lines != expected:
        raise RuntimeError(f"Missing or out-of-order AVSession actions: {lines}")


def check_background(pid):
    if shell(f"touch {FILES}/check-background && echo OK") != "OK":
        raise RuntimeError("Cannot start background test")
    print(shell("uitest uiInput keyEvent Home", timeout=90))
    print(shell("power-shell suspend"))
    report = await_report(pid, "avsession.txt", "passed", 250)
    check_media_report(report)
    with open(os.environ["GITHUB_STEP_SUMMARY"], "a") as summary:
        print("### Eclipse Oniro · AVSession", file=summary)
        for line in report.splitlines():
            print(f"- {line}", file=summary)
    start_ability()
    require_original_process(pid)
    if shell(f"touch {FILES}/foreground.ack && echo OK") != "OK":
        raise RuntimeError("Cannot acknowledge foreground return")


def check_flow(pid):
    deadline = time.monotonic() + 1050
    observed = ()
    while time.monotonic() < deadline:
        report = shell(f"if test -f {FILES}/cloud-flow.txt; then cat {FILES}/cloud-flow.txt; fi")
        require_original_process(pid)
        steps = tuple(report.splitlines())
        if steps != observed:
            (OUT / "cloud-flow.txt").write_text(report)
            print(report)
            if steps[:len(observed)] != observed or steps != STEPS[:len(steps)]:
                raise RuntimeError("Failed or out-of-order Compose UI test")
            for step in steps[len(observed):]:
                if step == "background":
                    check_background(pid)
                elif step.startswith("screen-"):
                    page = step.removeprefix("screen-")
                    screenshot(page)
                    require_original_process(pid)
                    if shell(f"touch {FILES}/{page}.ack && echo OK") != "OK":
                        raise RuntimeError(f"Could not acknowledge {page} screenshot")
            observed = steps
        if observed == STEPS:
            with open(os.environ["GITHUB_STEP_SUMMARY"], "a") as summary:
                print("### Eclipse Oniro ARM64 · Star Music Compose UI", file=summary)
                for step in STEPS:
                    print(f"- {step}", file=summary)
            return
        time.sleep(3)
    raise RuntimeError("Incomplete Compose UI test")


def diagnostics():
    try:
        if TARGET in hdc("list", "targets"):
            print(shell("power-shell wakeup"))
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
    launcher = Path(os.environ["RUNNER_TEMP"]) / "oniro/images/run.sh"
    command = ["bash", str(launcher), "--headless", "--accel", "tcg", "--connect", TARGET,
               "--audio", "none", "--gpu", "off", "-r", "540x960", "-s", "4", "-m", "4096M"]
    with (OUT / "qemu.log").open("w") as log:
        process = subprocess.Popen(command, stdin=subprocess.DEVNULL, stdout=log,
                                   stderr=subprocess.STDOUT, start_new_session=True)
    try:
        print(hdc("start", timeout=60))
        wait_for_guest(process)
        pid = upgrade()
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
