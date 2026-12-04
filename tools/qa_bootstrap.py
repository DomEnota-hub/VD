#!/usr/bin/env python3
"""Exercise the real launcher in one process/network namespace with the emulator."""
import os
from pathlib import Path
import re
import subprocess
import struct
import sys
import time
import xml.etree.ElementTree as ET
from qa_ui import find_label, password_field, permission_deny_button

repo = Path(__file__).resolve().parents[1]
sdk = Path(sys.argv[1]).resolve()
avd_home = Path(sys.argv[2]).resolve()
out = repo / "docs/qa/foundation"
out.mkdir(parents=True, exist_ok=True)
env = os.environ.copy()
env.update(ANDROID_HOME=str(sdk), ANDROID_AVD_HOME=str(avd_home), ANDROID_I_WANT_MY_TCG="yes")
adb = str(sdk / "platform-tools/adb")
existing = "--existing-emulator" in sys.argv
visual = "--visual" in sys.argv
visual_out = repo / "docs/qa/visual"
if visual:
    # Never run the screenshot-permission scenario on a personal device.
    if not existing or os.environ.get("GITHUB_ACTIONS") != "true" or os.environ.get("RUNNER_ENVIRONMENT") != "github-hosted":
        raise RuntimeError("Visual QA requires a disposable GitHub-hosted CI emulator")
    visual_out.mkdir(parents=True, exist_ok=True)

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

def assert_import_service_private(package):
    # Exercise the OS component boundary as shell UID, never inject an app run permit.
    result = subprocess.run([adb, "-s", "emulator-5554", "shell", "am", "start-foreground-service",
        "-n", package + "/com.domenota.arcanum.ImportService",
        "--es", "import_batch", "qa-denied-batch", "--es", "import_run_permit", "not-issued"],
        env=env, capture_output=True, text=True, timeout=30)
    evidence = f"exit={result.returncode}\n" + result.stdout + result.stderr
    (out / "service-external-denial.txt").write_text(evidence)
    if "not exported" not in evidence.lower() or "com.domenota.arcanum.ImportService" not in evidence:
        raise AssertionError("OS did not reject the internal import service as not exported")


def tap_wizard_label(package, label, name):
    # Use the actual UI; no preferences injection or authentication bypass.
    for attempt in range(10):
        tree = dump(f"{name}-{attempt:02d}.xml")
        nodes = list(tree.iter("node"))
        control = find_label(tree, package, label)
        if control is not None:
            tap(control)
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

def wait_app_node(package, predicate, name, scroll=False):
    for attempt in range(12):
        tree = dump(f"{name}-{attempt:02d}.xml")
        nodes = [node for node in tree.iter("node") if node.attrib.get("package") == package]
        found = next((node for node in nodes if predicate(node)), None)
        if found is not None:
            return found
        if scroll:
            candidates = [node for node in nodes if node.attrib.get("scrollable") == "true"
                          and node.attrib.get("bounds")]
            if candidates:
                x1, y1, x2, y2 = bounds(max(candidates, key=lambda node:
                    (bounds(node)[2]-bounds(node)[0]) * (bounds(node)[3]-bounds(node)[1])))
                run("-s", "emulator-5554", "shell", "input", "swipe",
                    str((x1+x2)//2), str(y1+(y2-y1)*9//10),
                    str((x1+x2)//2), str(y1+(y2-y1)//10), "450")
        time.sleep(1)
    raise AssertionError(f"App screen/control not found: {name}")

def navigate_visual(package, destination):
    tap(wait_app_node(package, lambda n: n.attrib.get("content-desc") == "Открыть меню", "menu"))
    # ArcanumRoot remembers drawer scroll across closes. A prior About/Settings
    # visit can leave Library above the viewport; first restore the known top.
    for attempt in range(12):
        tree = dump(f"drawer-reset-top-{attempt:02d}.xml")
        if find_label(tree, package, "Персональная медиатека") is not None:
            break
        scrolls = [node for node in tree.iter("node") if node.get("package") == package
                   and node.get("scrollable") == "true" and node.get("bounds")]
        if scrolls:
            x1,y1,x2,y2 = bounds(max(scrolls, key=lambda node:
                (bounds(node)[2]-bounds(node)[0])*(bounds(node)[3]-bounds(node)[1])))
            run("-s", "emulator-5554", "shell", "input", "swipe",
                str((x1+x2)//2), str(y1+(y2-y1)//10),
                str((x1+x2)//2), str(y1+(y2-y1)*9//10), "450")
        time.sleep(1)
    else:
        raise AssertionError("Drawer did not return to its known top")
    tap(wait_app_node(package, lambda n: n.attrib.get("text") == destination, "destination", scroll=True))

def set_screenshot_block(package, blocked):
    label = "Запрет скриншотов и записи экрана"
    def switch(node):
        return node.attrib.get("content-desc") == label and node.attrib.get("checkable") == "true"
    node = wait_app_node(package, switch, "screenshot-switch", scroll=True)
    desired = str(blocked).lower()
    if node.attrib.get("checked") != desired:
        if node.attrib.get("enabled") != "true":
            raise AssertionError("Screenshot setting is disabled")
        tap(node)
    wait_app_node(package, lambda n: switch(n) and n.attrib.get("checked") == desired,
                     "screenshot-switch-confirmed")

def capture_visual(package, name, expected):
    # A screenshot is evidence for manual review, not a visual pass.
    tree = dump(f"visual-{name}.xml")
    nodes = [node for node in tree.iter("node") if node.attrib.get("package") == package]
    if not any(expected(node) for node in nodes):
        raise AssertionError(f"Wrong app screen before screenshot: {name}")
    png = subprocess.run([adb, "-s", "emulator-5554", "exec-out", "screencap", "-p"],
                         env=env, check=True, capture_output=True, timeout=30).stdout
    if len(png) < 33 or png[:8] != b"\x89PNG\r\n\x1a\n" or png[12:16] != b"IHDR":
        raise AssertionError("Invalid PNG screenshot")
    width, height = struct.unpack(">II", png[16:24])
    if not (width > 0 and height > 0):
        raise AssertionError("Empty screenshot dimensions")
    (visual_out / f"{name}.png").write_bytes(png)
    (visual_out / f"{name}.xml").write_bytes(ET.tostring(tree, encoding="utf-8"))
    print(f"Captured {name}: {width}x{height}; manual review required", flush=True)

def wait_label(package, label, name, scroll=False):
    return wait_app_node(package, lambda node: node.attrib.get("text") == label,
                         name, scroll=scroll)


def wait_label_absent(package, label, name):
    for attempt in range(12):
        tree = dump(f"{name}-{attempt:02d}.xml")
        if not any(node.get("package") == package and node.get("text") == label
                   for node in tree.iter("node")):
            return
        time.sleep(1)
    raise AssertionError("Dialog/control did not close: " + name)


def fill_pin(package, label, pin, name):
    # Only the masked, unambiguous password EditText found in a fresh hierarchy.
    for attempt in range(12):
        tree = dump(f"{name}-field-{attempt:02d}.xml")
        field = password_field(tree, package, label)
        if field is not None:
            tap(field)
            run("-s", "emulator-5554", "shell", "input", "text", pin)
            return
        scrolls = [n for n in tree.iter("node") if n.get("package") == package and
                   n.get("scrollable") == "true" and n.get("bounds")]
        if scrolls:
            x1,y1,x2,y2 = bounds(max(scrolls, key=lambda n:
                (bounds(n)[2]-bounds(n)[0])*(bounds(n)[3]-bounds(n)[1])))
            run("-s", "emulator-5554", "shell", "input", "swipe",
                str((x1+x2)//2), str(y1+(y2-y1)*9//10),
                str((x1+x2)//2), str(y1+(y2-y1)//10), "450")
        time.sleep(1)
    raise AssertionError("Masked PIN field not found; inspect " + name)


def assert_locked(package, name):
    wait_label(package, "Arcanum заблокирован", name)
    tree = dump(name + "-private-content-hidden.xml")
    app_nodes = [n for n in tree.iter("node") if n.get("package") == package]
    assert not any(n.get("text") == "0 материалов" or
                   n.get("content-desc") == "Открыть меню" for n in app_nodes), "Catalog leaked behind gate"


def wait_rotation(expected, name):
    for attempt in range(12):
        if dump(f"{name}-{attempt:02d}.xml").get("rotation") == str(expected):
            return
        time.sleep(1)
    raise AssertionError("Requested rotation did not occur")


def deny_setup_permissions(package):
    denied = 0
    for attempt in range(20):
        tree = dump(f"permissions-denial-{attempt:02d}.xml")
        if find_label(tree, package, "Arcanum заблокирован") is not None:
            raise AssertionError("Own permission dialog falsely locked the authorized setup")
        button = permission_deny_button(tree)
        if button is not None:
            tap(button)
            denied += 1
        elif denied and find_label(tree, package, "Предоставить разрешения") is not None:
            # The app button is enabled only after the complete permission
            # launcher result; do not confuse a gap between two OS dialogs.
            return denied
        time.sleep(1)
    raise AssertionError("Actual OS permission denial/result was not observed")


def native_pin_flow(package):
    # PIN6 was configured through the actual fresh onboarding above.
    # No preferences injection, clearing data or biometric simulation.
    pin = "246810"  # public synthetic fixture, never a user's PIN
    navigate_visual(package, "Все материалы")
    wait_label(package, "0 материалов", "pin-library")
    # Rotation must not lock an authorized foreground session.
    run("-s", "emulator-5554", "shell", "settings", "put", "system", "accelerometer_rotation", "0")
    run("-s", "emulator-5554", "shell", "settings", "put", "system", "user_rotation", "1")
    wait_rotation(1, "pin-landscape")
    wait_label(package, "0 материалов", "pin-rotation-authorized")
    run("-s", "emulator-5554", "shell", "settings", "put", "system", "user_rotation", "0")
    wait_rotation(0, "pin-portrait")
    navigate_visual(package, "Заблокировать")
    assert_locked(package, "pin-manual-locked")
    fill_pin(package, "Введите PIN-код", "111111", "pin-wrong")
    wait_label(package, "Неверный PIN-код.", "pin-wrong-result")
    assert_locked(package, "pin-still-locked")
    fill_pin(package, "Введите PIN-код", pin, "pin-correct")
    wait_label(package, "0 материалов", "pin-unlocked")
    run("-s", "emulator-5554", "shell", "input", "keyevent", "3")
    for _ in range(12):
        activities = run("-s", "emulator-5554", "shell", "dumpsys", "activity", "activities")
        resumed = [line for line in activities.splitlines() if "topResumedActivity=" in line]
        if resumed and all(package not in line for line in resumed):
            break
        time.sleep(1)
    else:
        raise AssertionError("Activity did not leave foreground; background scenario untested")
    run("-s", "emulator-5554", "shell", "am", "start", "-W", "-n",
        package + "/com.domenota.arcanum.MainActivity")
    assert_locked(package, "pin-background-return")
    fill_pin(package, "Введите PIN-код", pin, "pin-background-unlock")
    wait_label(package, "0 материалов", "pin-background-catalog")
    run("-s", "emulator-5554", "shell", "input", "keyevent", "223")
    for _ in range(10):
        power = run("-s", "emulator-5554", "shell", "dumpsys", "power")
        if "mWakefulness=Asleep" in power or "mWakefulness=Dozing" in power:
            break
        time.sleep(1)
    else:
        raise AssertionError("Screen did not enter sleep; screen-off scenario untested")
    run("-s", "emulator-5554", "shell", "input", "keyevent", "224")
    run("-s", "emulator-5554", "shell", "wm", "dismiss-keyguard")
    assert_locked(package, "pin-screen-off-return")
    fill_pin(package, "Введите PIN-код", pin, "pin-screen-off-unlock")
    wait_label(package, "0 материалов", "pin-screen-off-catalog")
    run("-s", "emulator-5554", "shell", "am", "force-stop", package)
    run("-s", "emulator-5554", "shell", "am", "start", "-W", "-n",
        package + "/com.domenota.arcanum.MainActivity")
    assert_locked(package, "pin-cold-start")
    fill_pin(package, "Введите PIN-код", pin, "pin-cold-unlock")
    wait_label(package, "0 материалов", "pin-cold-catalog")
    navigate_visual(package, "Настройки")
    tap_wizard_label(package, "Изменить способ доступа", "pin-reauth-start")
    wait_label(package, "Подтвердите текущий способ доступа", "pin-reauth-required")
    fill_pin(package, "Введите PIN-код", "111111", "pin-reauth-wrong")
    wait_label(package, "Неверный PIN-код.", "pin-reauth-wrong-result")
    wait_label(package, "Подтвердите текущий способ доступа", "pin-reauth-not-bypassed")
    fill_pin(package, "Введите PIN-код", pin, "pin-reauth-correct")
    wait_label(package, "Новый способ доступа", "pin-reauth-accepted")
    tap_wizard_label(package, "Отмена", "pin-reauth-cancel")
    wait_label_absent(package, "Новый способ доступа", "pin-reauth-dialog-closed")
    wait_label(package, "PIN-код", "pin-mode-retained")
    tap_wizard_label(package, "Заблокировать", "pin-throttle-lock")
    assert_locked(package, "pin-throttle-before")
    for attempt in range(5):
        fill_pin(package, "Введите PIN-код", "111111", f"pin-throttle-{attempt+1}")
        wait_label(package, "Неверный PIN-код.", f"pin-throttle-error-{attempt+1}")
    blocked = lambda n: n.get("text", "").startswith("Повторите попытку через ")
    wait_app_node(package, blocked, "pin-throttle-active")
    run("-s", "emulator-5554", "shell", "am", "force-stop", package)
    run("-s", "emulator-5554", "shell", "am", "start", "-W", "-n",
        package + "/com.domenota.arcanum.MainActivity")
    assert_locked(package, "pin-throttle-cold")
    wait_app_node(package, blocked, "pin-throttle-persisted")
    (out / "security-result.txt").write_text(
        "PASS: actual Activity/UI PIN6 setup; wrong/correct PIN; manual lock; foreground rotation; "
        "HOME/return; screen-off/return; cold start; current-PIN reauthorization/cancel; "
        "five-failure throttle retained after force-stop. Airplane mode.\n"
        "Not tested: physical sensor, OS credential fallback, real phone/OEM recents, "
        "SAF/Share/provider lifecycle, imports or performance. No visual acceptance.\n")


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
        if visual and run("-s", "emulator-5554", "shell", "getprop", "ro.kernel.qemu").strip() != "1":
            raise RuntimeError("Visual QA refuses non-emulator devices")
        run("-s", "emulator-5554", "shell", "wm", "dismiss-keyguard")
        apk = repo / "app/build/outputs/apk/debug/app-debug.apk"
        assert apk.is_file(), "Debug APK must be built before QA"
        install = run("-s", "emulator-5554", "install", "-r", str(apk), timeout=120)
        assert "Success" in install, install
        package = "com.domenota.arcanum.debug"
        assert_import_service_private(package)
        resolved = run("-s", "emulator-5554", "shell", "cmd", "package", "resolve-activity", "--brief", package)
        (out / "resolved-activity.txt").write_text(resolved)
        assert "com.domenota.arcanum.MainActivity" in resolved, resolved
        run("-s", "emulator-5554", "shell", "cmd", "connectivity", "airplane-mode", "enable")
        launch = run("-s", "emulator-5554", "shell", "am", "start", "-W", "-n",
                     package + "/com.domenota.arcanum.MainActivity", timeout=120)
        (out / "launch.txt").write_text(launch)
        assert "Error" not in launch, launch
        # Fresh disposable CI install. Visual keeps explicit NONE. Full tests
        # protected onboarding and real OS permission refusal without clearing data.
        tap_wizard_label(package, "Продолжить", "welcome")
        if visual:
            tap_wizard_label(package, "Без защиты", "protection")
        else:
            tap_wizard_label(package, "PIN-код", "protection")
            fill_pin(package, "Новый PIN-код", "246810", "setup-pin-new")
            fill_pin(package, "Подтвердите PIN-код", "246810", "setup-pin-confirm")
        tap_wizard_label(package, "Сохранить способ доступа", "save-protection")
        denied_permissions = 0
        if not visual:
            tap_wizard_label(package, "Предоставить разрешения", "request-permissions")
            denied_permissions = deny_setup_permissions(package)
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
        if not visual:
            (out / "permissions-result.txt").write_text(
                f"PASS: PIN6 onboarding; {denied_permissions} actual OS permission dialogs denied; "
                "own dialog did not force reauthentication; setup completed to real empty Room catalog.\n")
        if visual:
            # Authorization has completed through the real wizard. Use only the
            # ordinary visible preference; no adb run-as, preference edits or bypass.
            navigate_visual(package, "Настройки")
            set_screenshot_block(package, False)
            capture_visual(package, "01-privacy-settings", lambda n:
                n.attrib.get("content-desc") == "Запрет скриншотов и записи экрана" and n.attrib.get("checked") == "false")
            navigate_visual(package, "Все материалы")
            wait_app_node(package, lambda n: n.attrib.get("text") == "0 материалов", "library")
            capture_visual(package, "02-empty-library", lambda n: n.attrib.get("text") == "0 материалов")
            tree = dump("library.xml")
        menu = next(node for node in tree.iter("node") if node.attrib.get("content-desc") == "Открыть меню")
        tap(menu)
        # Drawer content can be taller than a single swipe, even at API 35.
        # Wait for the drawer and keep bounded UI dumps for diagnosis.
        tree = dump("drawer.xml")
        if visual:
            wait_app_node(package, lambda n: n.attrib.get("text") == "Персональная медиатека", "drawer")
            capture_visual(package, "03-drawer", lambda n: n.attrib.get("text") == "Персональная медиатека")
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
        if visual:
            capture_visual(package, "04-about", lambda n: n.attrib.get("text") == "Версия 0.1.0-test")
            navigate_visual(package, "Настройки")
            set_screenshot_block(package, True)
            (visual_out / "review.txt").write_text(
                "Actual debug screens; fresh CI emulator; synthetic/empty catalog only.\n"
                "Screenshot setting restored through UI. No automatic visual acceptance.\n"
                "Review all PNGs for visible app content, clipping, spacing, colors and reference match.\n")
        if not visual:
            native_pin_flow(package)
        crash = run("-s", "emulator-5554", "logcat", "-b", "crash", "-d")
        (out / "crash.log").write_text(crash)
        assert "Process: " + package not in crash, crash
        (out / "result.txt").write_text(
            ("PASS: API35 existing CI emulator; " if existing else "PASS: API35 software emulator; ") + "debug install; real resolved launcher; airplane mode; " +
            ("explicit NONE onboarding, optional permissions skipped; " if visual else
             "PIN6 onboarding, actual OS permissions denied; ") +
            "empty Room catalog 0 материалов; menu and About show actual version; no app crash.\n"
            "Not a physical-device test. No import/viewer/performance/update scenario tested.\n"
        )
        print("PASS: real launcher, empty catalog, menu, About, airplane mode; no app crash", flush=True)
    finally:
        # Preserve evidence also when QA fails before its normal logcat collection.
        for filename, args in [("crash-final.log", ("logcat", "-b", "crash", "-d")),
                               ("activity-final.txt", ("shell", "dumpsys", "activity", "activities")),
                               ("anr-final.txt", ("shell", "dumpsys", "activity", "lastanr")),
                               ("window-final.txt", ("shell", "dumpsys", "window", "windows")),
                               ("memory-final.txt", ("shell", "dumpsys", "meminfo")),
                               ("system-final.log", ("logcat", "-b", "all", "-d"))]:
            try:
                (out / filename).write_text(run("-s", "emulator-5554", *args, check=False, timeout=15))
            except Exception as diagnostic_error:
                print(f"Could not collect {filename}: {type(diagnostic_error).__name__}", flush=True)
        try:
            run("-s", "emulator-5554", "shell", "settings", "put", "system", "user_rotation", "0", check=False, timeout=10)
        except Exception:
            pass
        if emulator is not None and emulator.poll() is None:
            emulator.terminate()
            try: emulator.wait(timeout=10)
            except subprocess.TimeoutExpired: emulator.kill()
        if not existing:
            run("kill-server", check=False)
