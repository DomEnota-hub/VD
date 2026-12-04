#!/usr/bin/env python3
"""Own the disposable KVM emulator; do not inject input into a booting HOME."""
import os
from pathlib import Path
import re
import subprocess
import sys
import tempfile
import time


def home_ready(window_dump):
    if 'Application Not Responding:' in window_dump:
        return False
    return any(re.search(r'mCurrentFocus=Window\{[^\n}]*\bu0 com\.android\.launcher3/', line)
               for line in window_dump.splitlines())


def read_home_window(bridge):
    return bridge('shell', 'dumpsys', 'window')


def main():
    if os.environ.get('GITHUB_ACTIONS') != 'true' or os.environ.get('RUNNER_ENVIRONMENT') != 'github-hosted':
        raise RuntimeError('Native CI launcher requires a disposable GitHub-hosted runner')
    if not os.access('/dev/kvm', os.R_OK | os.W_OK):
        raise RuntimeError('KVM is required; do not silently fall back to software emulation')
    sdk = Path(os.environ['ANDROID_HOME']).resolve()
    repo = Path(__file__).resolve().parents[1]
    out = repo / 'docs/qa/foundation'
    out.mkdir(parents=True, exist_ok=True)
    image = 'system-images;android-35;default;x86_64'
    subprocess.run(['sdkmanager', 'emulator', image], check=True)
    with tempfile.TemporaryDirectory(prefix='arcanum-ci-avd-') as avd_home:
        env = dict(os.environ, ANDROID_AVD_HOME=avd_home)
        subprocess.run(['avdmanager', 'create', 'avd', '--force', '--name', 'arcanum-ci35',
                        '--package', image, '--device', 'pixel_2'], input='no\n', text=True, env=env, check=True)
        config = Path(avd_home) / 'arcanum-ci35.avd/config.ini'
        with config.open('a') as stream:
            stream.write('\nhw.cpu.ncore=2\nhw.ramSize=2048\n')
        adb = [str(sdk / 'platform-tools/adb'), '-s', 'emulator-5554']

        def bridge(*args, timeout=20, check=True):
            return subprocess.run(adb + list(args), env=env, check=check, timeout=timeout,
                                  capture_output=True, text=True).stdout

        subprocess.run([str(sdk / 'platform-tools/adb'), 'start-server'], env=env, check=True)
        with (out / 'ci-emulator.log').open('w') as log:
            emulator = subprocess.Popen([str(sdk / 'emulator/emulator'), '-avd', 'arcanum-ci35',
                '-port', '5554', '-accel', 'on', '-no-window', '-gpu', 'swiftshader_indirect',
                '-no-snapshot', '-noaudio', '-no-boot-anim', '-no-metrics'],
                env=env, stdout=log, stderr=subprocess.STDOUT)
            try:
                deadline = time.monotonic() + 300
                consecutive = 0
                attempt = 0
                while time.monotonic() < deadline:
                    if emulator.poll() is not None:
                        raise RuntimeError('Emulator exited before HOME readiness; inspect ci-emulator.log')
                    attempt += 1
                    try:
                        booted = bridge('shell', 'getprop', 'sys.boot_completed', check=False).strip() == '1'
                        if booted:
                            # WindowManager command, no synthetic key/touch event.
                            bridge('shell', 'wm', 'dismiss-keyguard')
                            window = read_home_window(bridge)
                            (out / 'boot-window-last.txt').write_text(window)
                            if 'Application Not Responding:' in window:
                                raise AssertionError('ANR before app launch; preserve diagnostics and fail')
                            consecutive = consecutive + 1 if home_ready(window) else 0
                            if consecutive >= 2:
                                (out / 'boot-readiness.txt').write_text(
                                    f'PASS: sys.boot_completed and two focused HOME observations; {attempt} polls; no injected input before readiness.\n')
                                break
                    except (subprocess.TimeoutExpired, subprocess.CalledProcessError) as error:
                        consecutive = 0
                        print(f'Waiting for boot/HOME: {type(error).__name__}', flush=True)
                    time.sleep(1)
                else:
                    raise TimeoutError('HOME did not become focused within 300s; do not start app QA')
                # Disable animation only after the initial system transition settled.
                for setting in ('window_animation_scale', 'transition_animation_scale', 'animator_duration_scale'):
                    bridge('shell', 'settings', 'put', 'global', setting, '0')
                subprocess.run([sys.executable, str(repo / 'tools/ci_native_qa.py')], env=env, check=True)
            finally:
                for filename, args in [('boot-system-final.log', ('logcat', '-b', 'all', '-d')),
                                       ('boot-window-final.txt', ('shell', 'dumpsys', 'window', 'windows'))]:
                    try:
                        (out / filename).write_text(bridge(*args, check=False))
                    except (subprocess.TimeoutExpired, OSError) as error:
                        print(f'Diagnostic {filename}: {error}', flush=True)
                try:
                    bridge('emu', 'kill', timeout=15, check=False)
                except (subprocess.TimeoutExpired, OSError):
                    pass
                try:
                    emulator.wait(timeout=10)
                except subprocess.TimeoutExpired:
                    emulator.kill()
                    emulator.wait(timeout=10)


if __name__ == '__main__':
    main()
