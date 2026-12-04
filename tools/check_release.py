#!/usr/bin/env python3
"""Check the actual merged release manifest and require an unsigned release artifact."""
import os
from pathlib import Path
import re
import subprocess
import sys

apk = Path(sys.argv[1]).resolve()
sdk = Path(os.environ["ANDROID_HOME"])
build_tools = sdk / "build-tools" / "35.0.0"
result = subprocess.run([str(build_tools / "aapt"), "dump", "xmltree", str(apk), "AndroidManifest.xml"],
                        check=True, text=True, capture_output=True).stdout
assert "android.permission.INTERNET" not in result, "INTERNET permission in release"
assert re.search(r"android:allowBackup.*=\(type 0x12\)0x0", result), "backup must be disabled"
assert "com.domenota.arcanum.debug" not in result, "debug package in release"
assert "com.domenota.arcanum" in result, "unexpected release applicationId"
service = next((block for block in re.split(r"(?m)^\s+E: (?:service|activity|provider|receiver)\b", result)
                if '"com.domenota.arcanum.ImportService"' in block), "")
assert service, "internal import service missing"
assert re.search(r"android:exported.*=\(type 0x12\)0x0", service), "import service must not be exported"
assert re.search(r"android:stopWithTask.*=\(type 0x12\)0x0", service), "confirmed import must survive closing the UI task"
assert re.search(r"android:foregroundServiceType.*=\(type 0x11\)0x1\b", service), "dataSync service type required"
export_service = next((block for block in re.split(r"(?m)^\s+E: (?:service|activity|provider|receiver)\b", result)
                       if '"com.domenota.arcanum.ExportService"' in block), "")
assert export_service, "internal export service missing"
assert re.search(r"android:exported.*=\(type 0x12\)0x0", export_service)
assert re.search(r"android:stopWithTask.*=\(type 0x12\)0x0", export_service)
assert re.search(r"android:foregroundServiceType.*=\(type 0x11\)0x1\b", export_service)
for permission in ("FOREGROUND_SERVICE", "FOREGROUND_SERVICE_DATA_SYNC", "WAKE_LOCK"):
    assert 'android.permission.' + permission + '"' in result, "missing import service permission: " + permission
verification = subprocess.run([str(build_tools / "apksigner"), "verify", str(apk)],
                              capture_output=True)
assert verification.returncode != 0, "release must remain unsigned for future local signing"
print("PASS: merged release has no INTERNET, backup disabled, release ID, unsigned APK and non-exported dataSync service")
