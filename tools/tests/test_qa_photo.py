import binascii
from pathlib import Path
import struct
import sys
import unittest
import xml.etree.ElementTree as ET
import zlib
sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from qa_photo import fixture_png, document_control, secure_focused_dialog, pending_photo_uri


class PhotoQaTest(unittest.TestCase):
    def test_pending_photo_lookup_requires_one_unambiguous_exact_name(self):
        name = "arcanum-qa-photo.png"
        pending = f"Row: 1 _id=42, _display_name={name}, is_pending=1"
        decoy = "Row: 0 _id=7, _display_name=arcanum-qa-photoXpng, is_pending=1"
        self.assertEqual(pending_photo_uri(decoy + "\n" + pending, name),
                         "content://media/external_primary/downloads/42")
        self.assertIsNone(pending_photo_uri("", name))
        self.assertIsNone(pending_photo_uri(pending.replace("is_pending=1", "is_pending=0"), name))
        self.assertIsNone(pending_photo_uri(pending + "\n" + pending.replace("_id=42", "_id=43"), name))

    def test_fixture_is_valid_bounded_real_png(self):
        png = fixture_png()
        self.assertEqual(png[:8], b'\x89PNG\r\n\x1a\n')
        at = 8
        chunks = {}
        while at < len(png):
            size = struct.unpack('>I', png[at:at+4])[0]
            kind = png[at+4:at+8]
            data = png[at+8:at+8+size]
            crc = struct.unpack('>I', png[at+8+size:at+12+size])[0]
            self.assertEqual(crc, binascii.crc32(kind+data) & 0xffffffff)
            chunks[kind] = data
            at += 12 + size
        self.assertEqual(struct.unpack('>II', chunks[b'IHDR'][:8]), (960, 640))
        raw = zlib.decompress(chunks[b'IDAT'])
        self.assertEqual(len(raw), 640 * (1+960*3))
        self.assertGreater(len(set(raw)), 5)
        self.assertRaises(ValueError, fixture_png, 100_000, 1)

    def test_document_selector_rejects_app_spoof_and_disabled_ancestor(self):
        tree = ET.fromstring('''<hierarchy><node package="com.domenota.arcanum.debug" text="Downloads" bounds="[0,0][100,50]"/>
            <node enabled="false"><node package="com.android.documentsui" text="Downloads" bounds="[0,0][100,50]"/></node>
            <node package="com.android.documentsui" text="Downloads" bounds="[0,100][100,150]"/></hierarchy>''')
        self.assertEqual(document_control(tree, labels=('Downloads',)).get('bounds'), '[0,100][100,150]')
        self.assertIsNone(document_control(tree, descriptions=('Show roots',)))

    def test_document_selector_accepts_known_google_provider(self):
        tree = ET.fromstring('<hierarchy><node package="com.google.android.documentsui" content-desc="Show roots" bounds="[0,0][48,48]"/></hierarchy>')
        self.assertIsNotNone(document_control(tree, descriptions=('Show roots',)))

    def test_only_focused_application_dialog_secure_flag_is_accepted(self):
        package = 'com.domenota.arcanum.debug'
        report = '''  Window #0 Window{abc u0 Photo}:
    mOwnerUid=10100 package=com.domenota.arcanum.debug appop=NONE
    mAttrs={(0,0)(fillxfill) ty=APPLICATION
      fl=DIM_BEHIND SECURE HARDWARE_ACCELERATED
  Window #1 Window{def u0 MainActivity}:
    mOwnerUid=10100 package=com.domenota.arcanum.debug appop=NONE
    mAttrs={(0,0)(fillxfill) ty=BASE_APPLICATION
      fl=SECURE HARDWARE_ACCELERATED
  mCurrentFocus=Window{abc u0 Photo}
'''
        self.assertTrue(secure_focused_dialog(report, package))
        self.assertFalse(secure_focused_dialog(report.replace('mCurrentFocus=Window{abc', 'mCurrentFocus=Window{def'), package))
        self.assertFalse(secure_focused_dialog(report.replace('DIM_BEHIND SECURE', 'DIM_BEHIND'), package))
        self.assertFalse(secure_focused_dialog(report, 'other.package'))
        self.assertFalse(secure_focused_dialog(report.replace('mCurrentFocus=Window{abc', 'mCurrentFocus=null #'), package))
