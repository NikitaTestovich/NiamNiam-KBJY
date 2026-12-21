import subprocess
import unittest
from pathlib import Path
from unittest.mock import call, patch

from install_emulator_image import install


class ImageInstallTest(unittest.TestCase):
    command = ["sdkmanager", "--install", "system-images;android-35;google_apis;x86_64", "--channel=0"]

    @patch("subprocess.run")
    def test_success_needs_one_install(self, run):
        install("sdkmanager")
        run.assert_called_once_with(self.command, check=True)

    @patch("subprocess.run")
    def test_archive_failure_retries_only_the_image(self, run):
        run.side_effect = [subprocess.CalledProcessError(1, self.command), None]
        install("sdkmanager")
        self.assertEqual(run.call_args_list, [call(self.command, check=True)] * 2)

    @patch("subprocess.run")
    def test_second_failure_stops_the_job(self, run):
        run.side_effect = subprocess.CalledProcessError(1, self.command)
        with self.assertRaises(subprocess.CalledProcessError):
            install("sdkmanager")
        self.assertEqual(run.call_count, 2)

    def test_workflow_prepares_matching_image_before_single_test_run(self):
        workflow = Path(__file__).resolve().parents[2] / ".github/workflows/android.yml"
        job = workflow.read_text(encoding="utf-8").split("\n  android-tests:\n")[1]
        self.assertLess(job.index("scripts/ci/install_emulator_image.py"), job.index("android-emulator-runner@"))
        for field in ("api-level: 35", "target: google_apis", "arch: x86_64"):
            self.assertIn(field, job)
        self.assertEqual(job.count(":app:createDebugAndroidTestCoverageReport"), 1)
        self.assertIn("verify_test_results.py", job)
        self.assertIn("if-no-files-found: error", job)
