import importlib.util
import os
import unittest
from pathlib import Path
from unittest.mock import patch


MODULE_PATH = Path(__file__).with_name("detect-validation-scope.py")
SPEC = importlib.util.spec_from_file_location("detect_validation_scope", MODULE_PATH)
MODULE = importlib.util.module_from_spec(SPEC)
assert SPEC and SPEC.loader
SPEC.loader.exec_module(MODULE)


class ValidationScopeTest(unittest.TestCase):
    def test_shared_build_files_force_full_scope(self):
        self.assertEqual(MODULE.classify_paths(["app/build.gradle.kts"]), "full")
        self.assertEqual(MODULE.classify_paths([".github/workflows/fix-error.yml"]), "full")

    def test_scanner_changes_are_targeted(self):
        self.assertEqual(MODULE.classify_paths(["app/src/main/java/com/example/service/screen/DraftVisionScanner.kt"]), "scanner")

    def test_sponsor_changes_are_targeted(self):
        self.assertEqual(MODULE.classify_paths(["server/economy/index.mjs"]), "sponsors")

    def test_ui_changes_are_targeted(self):
        self.assertEqual(MODULE.classify_paths(["app/src/main/res/values/strings.xml"]), "ui")

    def test_unknown_changes_are_full(self):
        self.assertEqual(MODULE.classify_paths(["app/src/main/java/com/example/data/SharedState.kt"]), "full")

    def test_docs_do_not_start_expensive_suites(self):
        outputs = MODULE.scope_outputs("docs")
        self.assertEqual(outputs["run_draft"], "false")
        self.assertEqual(outputs["run_sponsor"], "false")
        self.assertEqual(outputs["run_release"], "false")
        self.assertEqual(outputs["run_native"], "false")

    def test_missing_previous_sha_falls_back_to_the_full_scope(self):
        with patch.dict(os.environ, {
            "COACH_BEFORE_SHA": "missing-previous-sha",
            "GITHUB_SHA": "HEAD",
        }, clear=False), patch.object(
            MODULE.subprocess,
            "run",
            side_effect=MODULE.subprocess.CalledProcessError(128, ["git", "diff"])
        ):
            self.assertEqual(MODULE.classify_paths(MODULE._changed_files()), "full")


if __name__ == "__main__":
    unittest.main()
