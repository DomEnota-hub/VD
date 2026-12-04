import sys
from pathlib import Path
import unittest
sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from ci_emulator import home_ready, read_home_window

class EmulatorReadinessTest(unittest.TestCase):
    def test_boot_completed_without_focused_window_is_not_ready(self):
        self.assertFalse(home_ready('mCurrentFocus=null\nmFocusedApp=ActivityRecord{com.android.launcher3/.uioverrides.QuickstepLauncher}'))
    def test_focused_launcher_is_ready(self):
        self.assertTrue(home_ready('mCurrentFocus=Window{1734c89 u0 com.android.launcher3/com.android.launcher3.uioverrides.QuickstepLauncher}'))
    def test_full30_system_anr_window_is_not_ready(self):
        self.assertFalse(home_ready('mCurrentFocus=Window{25a7093 u0 Application Not Responding: com.android.launcher3}\nmFocusedApp=ActivityRecord{com.android.launcher3/.uioverrides.QuickstepLauncher}'))
    def test_app_anr_is_never_ready_even_with_stale_home_focus(self):
        self.assertFalse(home_ready('mCurrentFocus=Window{123 u0 com.android.launcher3/.Launcher}\nWindow{456 Application Not Responding: com.domenota.arcanum.debug}'))
    def test_another_application_is_not_home_readiness(self):
        self.assertFalse(home_ready('mCurrentFocus=Window{123 u0 com.domenota.arcanum.debug/.MainActivity}'))

class WindowReportTest(unittest.TestCase):
    def test_reads_focus_from_complete_report_not_windows_only_section(self):
        # Full30 windows-only artifact has windows/topFocusedDisplay but no mCurrentFocus.
        windows_only = "WINDOW MANAGER WINDOWS (dumpsys window windows)\n  mTopFocusedDisplayId=0\n"
        complete = windows_only + "  mCurrentFocus=Window{1734c89 u0 com.android.launcher3/.Launcher}\n"
        def bridge(*args):
            if args == ('shell', 'dumpsys', 'window', 'windows'): return windows_only
            if args == ('shell', 'dumpsys', 'window'): return complete
            raise AssertionError('Unexpected diagnostic command: ' + repr(args))
        self.assertTrue(home_ready(read_home_window(bridge)))
