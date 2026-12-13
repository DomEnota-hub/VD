import sys
import unittest
from pathlib import Path
sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import ci_plan

class CiPlanTest(unittest.TestCase):
    def test_full_no_emulator(self):
        for tier in ("full", "integration"):
            self.assertEqual(ci_plan.ALL, ci_plan.select("push", "[ci " + tier + "]")[2])
        self.assertEqual(ci_plan.ALL, ci_plan.select("pull_request")[2])
    def test_resume_only_expected_changes(self):
        self.assertEqual(("resume", "all", ci_plan.ALL), ci_plan.select("push", "[ci resume]"))
        ci_plan.validate_resume(ci_plan.RESUME_BASE, ["app/build.gradle.kts", "tools/ci_plan.py"])
        with self.assertRaises(ValueError):
            ci_plan.validate_resume(ci_plan.RESUME_BASE, ["app/src/main/AndroidManifest.xml"])
        with self.assertRaises(ValueError):
            ci_plan.validate_resume("wrong", [])
        with self.assertRaises(ValueError):
            ci_plan.select("workflow_dispatch", requested_tier="resume")
    def test_independent_scopes(self):
        self.assertEqual(["Core", "App"], ci_plan.select("push", "[ci fast]")[2])
        self.assertEqual(["Build", "Lint", "Core", "App"], ci_plan.select("push", "[ci preview]")[2])
        self.assertEqual(("import-preview", "all", ["Build", "App"]), ci_plan.select("push", "[ci import-preview]"))
        self.assertEqual(("documents-preview", "all", ["Build", "App"]), ci_plan.select("push", "[ci documents-preview]"))
        self.assertEqual(("people-preview", "all", ["Build", "Core", "App"]), ci_plan.select("push", "[ci people-preview]"))
        self.assertEqual(("people-ui-retry", "all", ["Build", "App"]), ci_plan.select("push", "[ci people-ui-retry]"))
        self.assertEqual(("playback-import", "all", ["Build", "Core", "App"]), ci_plan.select("push", "[ci playback-import]"))
        self.assertEqual(("pdf-edit-preview", "all", ["Build", "Core", "App"]), ci_plan.select("push", "[ci pdf-edit-preview]"))
        self.assertEqual(("device-fixes", "all", ["Build", "App"]), ci_plan.select("push", "[ci device-fixes]"))
        self.assertEqual(("pdf-catalog", "all", ["Build", "Core", "App"]), ci_plan.select("push", "[ci pdf-catalog]"))
        self.assertEqual(("pdf-handles", "all", ["Build", "App"]), ci_plan.select("push", "[ci pdf-handles]"))
        self.assertEqual(("catalog-controls", "all", ["Build", "App"]), ci_plan.select("push", "[ci catalog-controls]"))
        self.assertEqual(("catalog-controls", "all", ["Build", "App"]), ci_plan.select("workflow_dispatch", requested_tier="catalog-controls"))
        self.assertEqual(("library-ui-fixes", "all", ["Build", "App"]), ci_plan.select("push", "[ci library-ui-fixes]"))
        self.assertEqual(("library-ui-fixes", "all", ["Build", "App"]), ci_plan.select("workflow_dispatch", requested_tier="library-ui-fixes"))
        self.assertEqual(("source-links", "all", ["Build", "Core", "App"]), ci_plan.select("push", "[ci source-links]"))
        self.assertEqual(("source-links", "all", ["Build", "Core", "App"]), ci_plan.select("workflow_dispatch", requested_tier="source-links"))
        self.assertEqual(("source-links-ui", "all", ["Build", "App"]), ci_plan.select("push", "[ci source-links-ui]"))
        self.assertEqual(("source-links-ui", "all", ["Build", "App"]), ci_plan.select("workflow_dispatch", requested_tier="source-links-ui"))
        self.assertEqual(("maintenance-110", "all", ["Build", "Core", "App"]), ci_plan.select("push", "[ci maintenance-110]"))
        self.assertEqual(("maintenance-110", "all", ["Build", "Core", "App"]), ci_plan.select("workflow_dispatch", requested_tier="maintenance-110"))
        self.assertEqual(("maintenance-110-retry", "all", ["Build", "Core"]), ci_plan.select("push", "[ci maintenance-110-retry]"))
        self.assertEqual(("maintenance-110-retry", "all", ["Build", "Core"]), ci_plan.select("workflow_dispatch", requested_tier="maintenance-110-retry"))
        for stage in ("Build", "Lint", "Core", "App", "UI"):
            self.assertEqual([stage], ci_plan.select("push", "[ci " + stage.lower() + "]")[2])
        self.assertEqual(("ui", "import-ui", ["UI"]), ci_plan.select("push", "[ci ui-import]"))
        self.assertEqual(("ui", "wake-ui", ["UI"]), ci_plan.select("push", "[ci ui-wake]"))
    def test_visual_is_manual_only(self):
        self.assertEqual(["Visual"], ci_plan.select("workflow_dispatch", requested_tier="visual")[2])
        with self.assertRaises(ValueError):
            ci_plan.select("push", "[ci visual]")
        with self.assertRaises(ValueError):
            ci_plan.select("workflow_dispatch", requested_tier="full", requested_scope="app")
