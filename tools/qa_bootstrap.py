#!/usr/bin/env python3
"""Exercise the real launcher in one process/network namespace with the emulator."""
import os
from pathlib import Path
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

repo = Path(__file__).resolve().parents[1]
sdk = Path(sys.argv[1]).resolve()
avd_home = Path(sys.argv[2]).resolve()
out = repo / "docs/qa/foundation"
out.mkdir(parents=True, exist_ok=True)
env = os.environ.copy()
env.update(ANDROID_HOME=str(sdk), ANDROID_AVD_HOME=str(avd_home), ANDROID_I_WANT_MY_TCG="yes")
adb = str(sdk / "platform-tools/adb")
existing = "--existing-emulator" in sys.argv

def run(*args, check=True, timeout=60):
    return subprocess.run([adb, *args], env=env, check=check,
                          capture_output=True, text=True, timeout=timeout).stdout

def bounds(node):
    values = list(map(int, re.findall(r"\d+", node.attrib["bounds"])))
    return values

def raw_dump(name):
    # A failed uiautomator dump can return success but leave no fresh XML (CI13).
    # Never accept a stale file, never treat an empty hierarchy as a passing check.
    device_path = "/sdcard/arcanum-ui.xml"
    for attempt in range(1, 5):
        suffix = f"{name}.attempt-{attempt}"
        try:
            run("-s", "emulator-5554", "shell", "rm", "-f", device_path, timeout=10)
            status = run("-s", "emulator-5554", "shell", "uiautomator", "dump",
                         device_path, timeout=45)
            (out / f"{suffix}.dump.txt").write_text(status)
            xml = run("-s", "emulator-5554", "exec-out", "cat", device_path, timeout=15)
            (out / f"{suffix}.raw.txt").write_text(xml)
            tree = ET.fromstring(xml)
            if tree.tag != "hierarchy" or tree.find("node") is None:
                raise ValueError("Missing or empty UI hierarchy")
            (out / name).write_text(xml)
            return tree
        except (ET.ParseError, ValueError, subprocess.CalledProcessError,
                subprocess.TimeoutExpired) as error:
            (out / f"{suffix}.error.txt").write_text(repr(error))
            print(f"UI dump {name}, attempt {attempt}/4: {type(error).__name__}", flush=True)
            if attempt == 4:
                raise RuntimeError(f"No valid fresh UI hierarchy for {name}; see diagnostics") from error
            time.sleep(2)

def tap(node):
    x1, y1, x2, y2 = bounds(node)
    run("-s", "emulator-5554", "shell", "input", "tap", str((x1+x2)//2), str((y1+y2)//2))

system_anr_count = 0

def dump(name):
    # CI11 evidence: Android system dialog Quickstep isn't responding covered Arcanum.
    # Only this exact system launcher ANR is eligible for bounded retry. App ANRs fail.
    global system_anr_count
    while True:
        tree = raw_dump(name)
        nodes = list(tree.iter("node"))
        launcher_anr = any(n.attrib.get("package") == "android" and
                           n.attrib.get("resource-id") == "android:id/alertTitle" and
                           n.attrib.get("text") == "Quickstep isn't responding" for n in nodes)
        if not launcher_anr:
            return tree
        system_anr_count += 1
        (out / f"quickstep-anr-{system_anr_count:02d}.xml").write_bytes(ET.tostring(tree, encoding="utf-8"))
        wait = next((n for n in nodes if n.attrib.get("package") == "android" and
                     n.attrib.get("resource-id") == "android:id/aerr_wait"), None)
        if system_anr_count > 3 or wait is None:
            raise AssertionError("System launcher ANR persists; inspect quickstep-anr XML")
        print("CI emulator: Quickstep system ANR; retrying Wait, not dismissing an app error", flush=True)
        tap(wait)
        time.sleep(3)

def tap_wizard_label(package, label, name):
    # Use the actual UI; no preferences injection or authentication bypass.
    for attempt in range(10):
        tree = dump(f"{name}-{attempt:02d}.xml")
        nodes = list(tree.iter("node"))
        matches = [node for node in nodes if node.attrib.get("text") == label]
        if not matches:
            matches = [node for node in nodes
                       if node.attrib.get("text", "").startswith(label + "\n") or
                       node.attrib.get("text", "").startswith(label + ", ")]
        visible = [n for n in matches if n.attrib.get("enabled") == "true" and n.attrib.get("bounds") and
                   bounds(n)[2] > bounds(n)[0] and bounds(n)[3] > bounds(n)[1]]
        if visible:
            tap(visible[0])
            return
        scrolls = [n for n in nodes if n.attrib.get("scrollable") == "true" and
                   n.attrib.get("package") == package and n.attrib.get("bounds")]
        if scrolls:
            x1,y1,x2,y2 = bounds(max(scrolls, key=lambda n:
                (bounds(n)[2]-bounds(n)[0])*(bounds(n)[3]-bounds(n)[1])))
            run("-s", "emulator-5554", "shell", "input", "swipe",
                str((x1+x2)//2), str(y1+(y2-y1)*9//10),
                str((x1+x2)//2), str(y1+(y2-y1)//10), "450")
        time.sleep(1)
    raise AssertionError(f"Wizard label not found: {label}; inspect {name}-*.xml")

with (out / "emulator.log").open("w") as log:
    emulator = None if existing else subprocess.Popen([
        str(sdk / "emulator/emulator"), "-avd", "arcanum-workspace35",
        "-accel", "off", "-gpu", "swiftshader_indirect", "-no-window", "-no-audio",
        "-no-snapshot", "-no-metrics", "-read-only", "-memory", "1536", "-cores", "2"
    ], env=env, stdout=log, stderr=subprocess.STDOUT)
    try:
        run("start-server")
        deadline = time.monotonic() + 600
        while time.monotonic() < deadline:
            if emulator is not None and emulator.poll() is not None:
                raise RuntimeError("Emulator exited; inspect emulator.log")
            try:
                if run("-s", "emulator-5554", "shell", "getprop", "sys.boot_completed", check=False, timeout=10).strip() == "1":
                    break
            except subprocess.TimeoutExpired:
                pass
            time.sleep(2)
        else:
            raise TimeoutError("Emulator did not complete boot in 600 seconds")
        print("Android boot completed", flush=True)
        run("-s", "emulator-5554", "shell", "input", "keyevent", "82")
        apk = repo / "app/build/outputs/apk/debug/app-debug.apk"
        assert apk.is_file(), "Debug APK must be built before QA"
        install = run("-s", "emulator-5554", "install", "-r", str(apk), timeout=120)
        assert "Success" in install, install
        package = "com.domenota.arcanum.debug"
        resolved = run("-s", "emulator-5554", "shell", "cmd", "package", "resolve-activity", "--brief", package)
        (out / "resolved-activity.txt").write_text(resolved)
        assert "com.domenota.arcanum.MainActivity" in resolved, resolved
        run("-s", "emulator-5554", "shell", "cmd", "connectivity", "airplane-mode", "enable")
        launch = run("-s", "emulator-5554", "shell", "am", "start", "-W", "-n",
                     package + "/com.domenota.arcanum.MainActivity", timeout=120)
        (out / "launch.txt").write_text(launch)
        assert "Error" not in launch, launch
        # Fresh CI emulator: explicitly choose NONE, then finish without optional permissions.
        # Do not silently downgrade an already protected installation.
        tap_wizard_label(package, "Продолжить", "welcome")
        tap_wizard_label(package, "Без защиты", "protection")
        tap_wizard_label(package, "Сохранить способ доступа", "save-protection")
        tap_wizard_label(package, "Завершить настройку", "permissions")
        deadline = time.monotonic() + 120
        while time.monotonic() < deadline:
            tree = dump("library.xml")
            texts = [node.attrib.get("text", "") for node in tree.iter("node")]
            if "Arcanum" in texts and "0 материалов" in texts:
                break
            time.sleep(2)
        else:
            raise AssertionError("Actual launcher UI did not show the empty Room catalog")
        menu = next(node for node in tree.iter("node") if node.attrib.get("content-desc") == "Открыть меню")
        tap(menu)
        # Drawer content can be taller than a single swipe, even at API 35.
        # Wait for the drawer and keep bounded UI dumps for diagnosis.
        tree = dump("drawer.xml")
        about = None
        for attempt in range(10):
            nodes = list(tree.iter("node"))
            about = next((node for node in nodes
                          if node.attrib.get("text") == "О приложении"), None)
            if about is not None:
                break
            candidates = [node for node in nodes
                          if node.attrib.get("scrollable") == "true"
                          and node.attrib.get("package") == package
                          and node.attrib.get("bounds")]
            if candidates:
                scroll = max(candidates, key=lambda node:
                             (bounds(node)[2]-bounds(node)[0]) *
                             (bounds(node)[3]-bounds(node)[1]))
                x1, y1, x2, y2 = bounds(scroll)
                run("-s", "emulator-5554", "shell", "input", "swipe",
                    str((x1+x2)//2), str(y1+(y2-y1)*9//10),
                    str((x1+x2)//2), str(y1+(y2-y1)//10), "450")
            time.sleep(1)
            tree = dump(f"drawer-scrolled-{attempt+1:02d}.xml")
        if about is None:
            raise AssertionError("About not visible after bounded drawer navigation; "
                                 "inspect drawer*.xml: " +
                                 repr([node.attrib.get("text", "") for node in tree.iter("node")]))
        tap(about)
        deadline = time.monotonic() + 30
        while True:
            tree = dump("about.xml")
            texts = [node.attrib.get("text", "") for node in tree.iter("node")]
            if "Версия 0.1.0-test" in texts:
                break
            if time.monotonic() >= deadline:
                raise AssertionError("About did not display the expected version: " + repr(texts))
            time.sleep(1)
        crash = run("-s", "emulator-5554", "logcat", "-b", "crash", "-d")
        (out / "crash.log").write_text(crash)
        assert "Process: " + package not in crash, crash
        (out / "result.txt").write_text(
            ("PASS: API35 existing CI emulator; " if existing else "PASS: API35 software emulator; ") + "debug install; real resolved launcher; airplane mode; "
            "explicit NONE onboarding; optional permissions skipped; empty Room catalog 0 материалов; menu and About show actual version; no app crash.\n"
            "Not a physical-device test. No import/viewer/performance/update scenario tested.\n"
        )
        print("PASS: real launcher, empty catalog, menu, About, airplane mode; no app crash", flush=True)
    finally:
        # Preserve evidence also when QA fails before its normal logcat collection.
        for filename, args in [("crash-final.log", ("logcat", "-b", "crash", "-d")),
                               ("activity-final.txt", ("shell", "dumpsys", "activity", "activities"))]:
            try:
                (out / filename).write_text(run("-s", "emulator-5554", *args, check=False, timeout=15))
            except Exception as diagnostic_error:
                print(f"Could not collect {filename}: {type(diagnostic_error).__name__}", flush=True)
        if emulator is not None and emulator.poll() is None:
            emulator.terminate()
            try: emulator.wait(timeout=10)
            except subprocess.TimeoutExpired: emulator.kill()
        if not existing:
            run("kill-server", check=False)
