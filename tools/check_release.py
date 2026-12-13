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
integrity_service = next((block for block in re.split(r"(?m)^\s+E: (?:service|activity|provider|receiver)\b", result)
                          if '"com.domenota.arcanum.IntegrityService"' in block), "")
assert integrity_service, "internal integrity service missing"
assert re.search(r"android:exported.*=\(type 0x12\)0x0", integrity_service)
assert re.search(r"android:stopWithTask.*=\(type 0x12\)0x0", integrity_service)
assert re.search(r"android:foregroundServiceType.*=\(type 0x11\)0x1\b", integrity_service)
for permission in ("FOREGROUND_SERVICE", "FOREGROUND_SERVICE_DATA_SYNC", "WAKE_LOCK"):
    assert 'android.permission.' + permission + '"' in result, "missing import service permission: " + permission
# Notices must be physically present in the shipped APK, not only in source.
import zipfile
import struct
with zipfile.ZipFile(apk) as archive:
    for name in ("Apache-2.0.txt", "PdfiumAndroid-1.0.32.txt", "dependencies.txt", "archive-notices.txt"):
        assert len(archive.read("assets/licenses/" + name)) > 100, "missing bundled notice: " + name
    # The physical writer must resolve the reviewed artifact family, not a stale
    # transitive provider or an unreviewed alternative Bouncy Castle variant.
    inventory = set(archive.read("assets/licenses/dependencies.txt").decode("utf-8").splitlines())
    assert "com.tom-roush:pdfbox-android:2.0.27.0" in inventory, "physical PDF writer absent"
    expected_bc = {f"org.bouncycastle:{module}-jdk15to18:1.87" for module in ("bcprov", "bcpkix", "bcutil")}
    selected_bc = {line for line in inventory if line.startswith(("org.bouncycastle:bcprov", "org.bouncycastle:bcpkix", "org.bouncycastle:bcutil"))}
    assert selected_bc == expected_bc, f"Unexpected PDF cryptography dependencies: {selected_bc}"
    for abi in ('arm64-v8a', 'x86_64'):
        for lib in ('libpdfium.so', 'libpdfiumandroid.so'):
            assert f'lib/{abi}/{lib}' in archive.namelist(), f'missing {abi}/{lib}'
    # 16 KiB Android devices use 64-bit ABIs. Inspect every 64-bit LOAD segment.
    for name in archive.namelist():
        if not name.startswith(("lib/arm64-v8a/", "lib/x86_64/")) or not name.endswith(".so"):
            continue
        data = archive.read(name)
        assert data[:4] == bytes((0x7f, 0x45, 0x4c, 0x46)) and data[4] == 2, name
        endian = "<" if data[5] == 1 else ">"
        offset = struct.unpack_from(endian + "Q", data, 32)[0]
        entry_size, count = struct.unpack_from(endian + "HH", data, 54)
        loads = [struct.unpack_from(endian + "IIQQQQQQ", data, offset + i * entry_size) for i in range(count)]
        assert any(p[0] == 1 for p in loads), name
        assert all(p[-1] >= 16384 for p in loads if p[0] == 1), "16 KiB ELF alignment: " + name

verification = subprocess.run([str(build_tools / "apksigner"), "verify", str(apk)],
                              capture_output=True)
assert verification.returncode != 0, "release must remain unsigned for future local signing"
print("PASS: merged release has no INTERNET, backup disabled, release ID, unsigned APK and non-exported dataSync service")
