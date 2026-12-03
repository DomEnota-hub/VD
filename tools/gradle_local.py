#!/usr/bin/env python3
"""Run Gradle using an explicitly supplied SDK/proxy environment, never credentials."""
import os
from pathlib import Path
import subprocess
import sys
from urllib.parse import urlsplit

root = Path(__file__).resolve().parents[1]
env = os.environ.copy()
proxy = urlsplit(env.get("HTTPS_PROXY", env.get("https_proxy", "")))
options = []
if proxy.hostname:
    if proxy.username or proxy.password:
        raise SystemExit("Authenticated proxies must be configured outside this helper.")
    for protocol in ("http", "https"):
        options.extend([f"-D{protocol}.proxyHost={proxy.hostname}",
                        f"-D{protocol}.proxyPort={proxy.port or 80}"])
raise SystemExit(subprocess.call([str(root / "gradlew"), *options, *sys.argv[1:]], cwd=root, env=env))
