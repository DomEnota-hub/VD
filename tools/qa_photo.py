"""Synthetic photo and strict UI/window selectors for disposable emulator QA."""
import binascii
import re
import struct
import zlib
from qa_ui import _visible_nodes

DOCUMENT_PACKAGES = ('com.android.documentsui', 'com.google.android.documentsui')


def fixture_png(width=960, height=640):
    if not (1 <= width <= 2048 and 1 <= height <= 2048):
        raise ValueError('Bounded fixture dimensions required')
    def chunk(kind, payload):
        return struct.pack('>I', len(payload)) + kind + payload + struct.pack('>I', binascii.crc32(kind + payload) & 0xffffffff)
    rows = bytearray()
    colors = ((255, 192, 0), (38, 180, 100), (56, 120, 230), (238, 238, 238))
    for y in range(height):
        rows.append(0)
        for x in range(width):
            color = colors[(2 if y >= height // 2 else 0) + (1 if x >= width // 2 else 0)]
            rows.extend((16, 16, 16) if x < 12 or y < 12 or x >= width-12 or y >= height-12 else color)
    return b'\x89PNG\r\n\x1a\n' + chunk(b'IHDR', struct.pack('>IIBBBBB', width, height, 8, 2, 0, 0, 0)) + chunk(b'IDAT', zlib.compress(bytes(rows), 6)) + chunk(b'IEND', b'')


def document_control(tree, labels=(), descriptions=(), resources=()):
    for package in DOCUMENT_PACKAGES:
        for node in _visible_nodes(tree, package):
            if (node.get('text') in labels or node.get('content-desc') in descriptions or
                    node.get('resource-id') in resources):
                return node
    return None


def secure_focused_dialog(report, package):
    focus = re.search(r'\bmCurrentFocus=Window\{([0-9a-fA-F]+)\b', report)
    if not focus:
        return False
    block = re.search(r'^  Window #\d+ Window\{' + re.escape(focus.group(1)) +
                      r'\b.*?(?=^  Window #|\Z)', report, re.MULTILINE | re.DOTALL)
    if not block:
        return False
    body = block.group(0)
    flags = re.search(r'^\s+fl=([^\n]*)', body, re.MULTILINE)
    return bool(re.search(r'\bpackage=' + re.escape(package) + r'(?=\s)', body) and
                re.search(r'\bty=APPLICATION(?=\s|\})', body) and flags and
                re.search(r'\bSECURE\b', flags.group(1)))


def pending_photo_uri(rows, filename):
    """Select exactly one pending row with the generated display name."""
    pattern = (r"Row: \d+ _id=([1-9]\d*), _display_name=" + re.escape(filename)
               + r", is_pending=([01])")
    matches = [match.groups() for row in rows.splitlines()
               if (match := re.fullmatch(pattern, row.strip()))]
    if len(matches) != 1 or matches[0][1] != "1":
        return None
    return "content://media/external_primary/downloads/" + matches[0][0]
