import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from check_slider_policy import APPROVED_SOURCE, COMPONENT, violations

class SliderPolicyTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name)
        self.write(COMPONENT, APPROVED_SOURCE)

    def write(self, name, content):
        path = self.root / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(content, encoding="utf-8")

    def test_round_component_and_normal_usage_pass(self):
        self.write("app/src/main/java/Viewer.kt", "AppSlider(value = 0.5f)")
        self.assertEqual([], violations(self.root))

    def test_raw_controls_aliases_and_xml_fail_in_all_production_variants(self):
        for path, code in [
            ("app/src/main/java/Viewer.kt", "Slider(value = 0.5f)"),
            ("core/new/src/main/kotlin/Foo.kt", "import androidx.compose.material3.Slider as Safe"),
            ("app/src/release/java/Foo.java", "new android.widget.SeekBar(context);"),
            ("app/src/debug/res/layout/bad.xml", "<SeekBar />"),
            ("feature/src/demo/kotlin/Foo.kt", "androidx.compose.material3.RangeSlider("),
        ]:
            with self.subTest(path=path):
                self.write(path, code)
                self.assertTrue(any(path in error for error in violations(self.root)))
                (self.root / path).unlink()

    def test_audited_component_cannot_restore_default_or_vertical_handle(self):
        for changed in [
            APPROVED_SOURCE.replace("drawCircle(color,radius,center)", "drawRect(color)"),
            APPROVED_SOURCE.replace("size(12.dp)", "size(2.dp, 28.dp)"),
            APPROVED_SOURCE.replace("height(12.dp)", "height(16.dp)"),
            APPROVED_SOURCE.replace("strokeWidth=4.dp.toPx()", "strokeWidth=16.dp.toPx()"),
            APPROVED_SOURCE.replace("thumb={Box(Modifier.size(12.dp))},", ""),
            APPROVED_SOURCE.replace("val center=Offset(x,centerY)", "val center=Offset(x,centerY-4f)"),
        ]:
            with self.subTest(changed=changed):
                self.assertNotEqual(APPROVED_SOURCE, changed)
                self.write(COMPONENT, changed)
                self.assertTrue(violations(self.root))

    def test_missing_component_fails(self):
        (self.root / COMPONENT).unlink()
        self.assertTrue(violations(self.root))

    def test_cli_is_a_hard_failure_not_a_warning(self):
        self.write("app/src/main/java/Bad.kt", "Slider(")
        script = Path(__file__).resolve().parents[1] / "check_slider_policy.py"
        proc = subprocess.run([sys.executable, str(script), str(self.root)], capture_output=True, text=True)
        self.assertNotEqual(0, proc.returncode)
        self.assertIn("FATAL UI-001", proc.stderr)

    def test_actual_production_sources(self):
        self.assertEqual([], violations(Path(__file__).resolve().parents[2]))

if __name__ == "__main__":
    unittest.main()
