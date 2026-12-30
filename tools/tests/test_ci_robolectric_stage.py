"""Regression: Core/App/UI use the same local Robolectric SDK without retrying tests."""
import os
import subprocess
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]

class CiRobolectricStageTest(unittest.TestCase):
    def run_stage(self, stage, scope="all", fail_prepare=False, shared=False, tier="full"):
        with tempfile.TemporaryDirectory() as tmp:
            work = Path(tmp)
            (work / "tools").mkdir()
            (work / "tools/check_slider_policy.py").write_text("pass\n")
            gradle = work / "gradlew"
            gradle.write_text('#!/bin/bash\nprintf "%s\\n" "$*" >> calls\nif [[ "$*" == *prepareRobolectricSdk* && "$FAIL_PREPARE" == 1 ]]; then exit 1; fi\n')
            gradle.chmod(0o755)
            sleep = work / "sleep"
            sleep.write_text("#!/bin/sh\nexit 0\n")
            sleep.chmod(0o755)
            env = dict(os.environ, PATH=tmp + os.pathsep + os.environ["PATH"], FAIL_PREPARE="1" if fail_prepare else "0", ARCANUM_SHARED_ROBOLECTRIC="true" if shared else "false")
            result = subprocess.run(["bash", str(ROOT / "tools/ci_stage.sh"), stage, tier, scope], cwd=work, env=env, capture_output=True, text=True, timeout=15)
            return result, (work / "calls").read_text().splitlines()

    def test_both_suites_use_local_sdk(self):
        for stage, scope, suite in (("App", "all", "logic"), ("UI", "all", "ui"), ("UI", "import-ui", "ui-import"), ("UI", "wake-ui", "ui-wake")):
            with self.subTest(stage=stage, scope=scope):
                result, calls = self.run_stage(stage, scope)
                self.assertEqual(0, result.returncode, result.stderr)
                self.assertEqual(2, len(calls))
                self.assertIn(":app:prepareRobolectricSdk", calls[0])
                self.assertIn("-ParcanumLocalRobolectric=true", calls[1])
                self.assertIn("-ParcanumTestSuite=" + suite, calls[1])
                self.assertIn(":app:testDebugUnitTest", calls[1])

    def test_preparation_failure_never_runs_test_jvms(self):
        for stage in ("Core", "App", "UI"):
            with self.subTest(stage=stage):
                result, calls = self.run_stage(stage, fail_prepare=True)
                self.assertNotEqual(0, result.returncode)
                self.assertEqual(3, len(calls))
                self.assertTrue(all(":app:prepareRobolectricSdk" in call for call in calls))

    def test_core_and_shared_preparation(self):
        for stage in ("Core", "App", "UI"):
            with self.subTest(stage=stage):
                result, calls = self.run_stage(stage, shared=True)
                self.assertEqual(0, result.returncode, result.stderr)
                self.assertEqual(1, len(calls))
                self.assertIn("-ParcanumLocalRobolectric=true", calls[0])
                self.assertIn("-ParcanumPreparedRobolectric=true", calls[0])
                self.assertNotIn("prepareRobolectricSdk", calls[0])
        result, calls = self.run_stage("Core")
        self.assertEqual(0, result.returncode, result.stderr)
        self.assertIn(":app:prepareRobolectricSdk", calls[0])
        self.assertIn(":core:storage:testDebugUnitTest", calls[1])
        result, calls = self.run_stage("Core", "model")
        self.assertEqual(0, result.returncode, result.stderr)
        self.assertEqual(1, len(calls))
        self.assertIn(":core:model:test", calls[0])

    def test_pdf_catalog_covers_new_storage_writer_rules_and_controls(self):
        for stage, required in (
            ("Core", (":core:database:testDebugUnitTest", "SmartCollectionsTest",
                      "PdfRewriteDaoTest", ":core:storage:testDebugUnitTest",
                      "PdfReplacementJournalTest", ":core:pdf:testDebugUnitTest", "PdfObjectWriterTest")),
            ("App", ("ThumbnailRequestLocksTest", "PdfPhysicalEditPlanTest",
                     "PdfPageOutputVerificationTest", "PdfCropRoutingUiTest",
                     "PdfReaderToolbarsTest", "CatalogRuleControlsTest", "PdfStagingCleanupTest")),
        ):
            with self.subTest(stage=stage):
                result, calls = self.run_stage(stage, shared=True, tier="pdf-catalog")
                self.assertEqual(0, result.returncode, result.stderr)
                self.assertEqual(1, len(calls))
                for item in required:
                    self.assertIn(item, calls[0])
                self.assertNotIn("assemble", calls[0])

    def test_catalog_controls_recovery_runs_only_the_affected_test_class(self):
        result, calls = self.run_stage("App", shared=True, tier="catalog-controls")
        self.assertEqual(0, result.returncode, result.stderr)
        self.assertEqual(1, len(calls))
        self.assertIn(":app:testDebugUnitTest --tests com.domenota.arcanum.CatalogRuleControlsTest", calls[0])
        self.assertEqual(1, calls[0].count("--tests "))
        self.assertNotIn(":core:", calls[0])
        self.assertNotIn("assemble", calls[0])
        result, calls = self.run_stage("Build", shared=True, tier="catalog-controls")
        self.assertEqual(0, result.returncode, result.stderr)
        self.assertEqual(1, len(calls))
        self.assertIn(":app:assembleRelease", calls[0])
        self.assertNotIn("assembleDebug", calls[0])
        self.assertNotIn("testDebugUnitTest", calls[0])

    def test_library_ui_fixes_is_targeted(self):
        result, calls = self.run_stage("App", shared=True, tier="library-ui-fixes")
        self.assertEqual(0, result.returncode, result.stderr)
        self.assertEqual(1, len(calls))
        expected = ("GalleryScrollProgressTest", "LibraryFastScrollUiTest", "DirectoryDisplayPreferencesTest",
                    "LibraryToolbarLayoutTest", "LibraryFilterCountTest", "CompactLandscapeTest", "AssignmentDialogLayoutTest")
        for test in expected:
            self.assertIn("--tests com.domenota.arcanum." + test, calls[0])
        self.assertEqual(len(expected), calls[0].count("--tests "))
        self.assertNotIn(":core:", calls[0])
        result, calls = self.run_stage("Build", shared=True, tier="library-ui-fixes")
        self.assertEqual(0, result.returncode, result.stderr)
        self.assertEqual(1, len(calls))
        self.assertIn(":app:assembleRelease", calls[0])
        self.assertNotIn("assembleDebug", calls[0])

    def test_source_links_checks_migration_and_affected_app_paths(self):
        for stage, required in (
            ("Core", ("MaterialLinksTest", "MaterialLinkRulesTest", "ImportDaoTest", "SmartCollectionsTest", "PdfRewriteDaoTest", "MigrationTest")),
            ("App", ("BulkLinkControlsTest", "ImportSourcesTest", "ImportServiceTest", "AssignmentDialogLayoutTest")),
        ):
            result, calls = self.run_stage(stage, shared=True, tier="source-links")
            self.assertEqual(0, result.returncode, result.stderr)
            self.assertEqual(1, len(calls))
            for name in required:
                self.assertIn(name, calls[0])
            self.assertNotIn("assemble", calls[0])
        result, calls = self.run_stage("Build", shared=True, tier="source-links")
        self.assertEqual(0, result.returncode, result.stderr)
        self.assertIn(":app:assembleRelease", calls[0])
        self.assertNotIn("assembleDebug", calls[0])

    def test_source_links_ui_reuses_core_and_runs_targeted_app(self):
        result, calls = self.run_stage("App", shared=True, tier="source-links-ui")
        self.assertEqual(0, result.returncode, result.stderr)
        self.assertEqual(1, len(calls))
        self.assertIn("BulkLinkControlsTest", calls[0])
        self.assertNotIn(":core:", calls[0])
        result, calls = self.run_stage("Build", shared=True, tier="source-links-ui")
        self.assertEqual(0, result.returncode, result.stderr)
        self.assertIn(":app:assembleRelease", calls[0])
