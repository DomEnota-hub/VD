#!/usr/bin/env python3
"""One complete command for emulator-runner, which executes script lines separately."""
import os
from pathlib import Path
import subprocess
import sys


def build_command(environment):
    tier = environment.get('CI_TIER')
    if tier not in ('full', 'visual'):
        raise ValueError('Native QA requires full or visual tier')
    sdk = environment.get('ANDROID_HOME')
    if not sdk:
        raise ValueError('ANDROID_HOME is required for native QA')
    avd = environment.get('ANDROID_AVD_HOME') or str(
        Path(environment.get('HOME', str(Path.home()))) / '.android' / 'avd')
    command = [sys.executable, str(Path(__file__).with_name('qa_bootstrap.py').resolve()),
               sdk, avd, '--existing-emulator']
    if tier == 'visual':
        command.append('--visual')
    return command


if __name__ == '__main__':
    raise SystemExit(subprocess.call(build_command(os.environ)))
