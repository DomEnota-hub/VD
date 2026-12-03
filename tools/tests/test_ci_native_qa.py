import sys
from pathlib import Path
import unittest
sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from ci_native_qa import build_command

class NativeDispatchTest(unittest.TestCase):
    def env(self, tier='full'):
        return {'CI_TIER': tier, 'ANDROID_HOME': '/sdk with spaces', 'HOME': '/runner home'}
    def test_full_uses_existing_emulator_without_visual(self):
        cmd = build_command(self.env())
        self.assertEqual('/sdk with spaces', cmd[2])
        self.assertEqual('/runner home/.android/avd', cmd[3])
        self.assertEqual('--existing-emulator', cmd[4])
        self.assertNotIn('--visual', cmd)
    def test_visual_adds_only_visual_flag(self):
        self.assertEqual(build_command(self.env()) + ['--visual'], build_command(self.env('visual')))
    def test_explicit_avd_path_is_one_argument(self):
        env = self.env(); env['ANDROID_AVD_HOME'] = '/avd folder'
        self.assertEqual('/avd folder', build_command(env)[3])
    def test_non_native_tiers_fail_before_launch(self):
        for tier in ['', 'fast', 'integration', 'unexpected']:
            with self.assertRaises(ValueError): build_command(self.env(tier))
    def test_missing_sdk_fails_before_launch(self):
        env = self.env(); del env['ANDROID_HOME']
        with self.assertRaises(ValueError): build_command(env)

if __name__ == '__main__': unittest.main()
