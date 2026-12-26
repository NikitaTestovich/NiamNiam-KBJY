import subprocess
import unittest
from unittest.mock import patch
from pathlib import Path

from prepare_android_runner import prepare


class RunnerPreparationTest(unittest.TestCase):
    limited = "Could not GET 'https://repo.maven.apache.org/maven2/org/junit/x.pom'.\n > Received status code 429 from server: Too Many Requests"

    @patch("prepare_android_runner.time.sleep")
    @patch("prepare_android_runner.subprocess.run")
    def test_limit_then_success(self, run, sleep):
        run.side_effect = [subprocess.CompletedProcess([], 1, self.limited), subprocess.CompletedProcess([], 0, "OK")]
        prepare()
        sleep.assert_called_once_with(60)
        self.assertEqual(run.call_count, 2)
        for args, _ in run.call_args_list:
            self.assertEqual(args[0][2], ":app:prepareAndroidRunner")
            self.assertNotIn(":app:connectedDebugAndroidTest", args[0])
            self.assertIn("strict", args[0])

    @patch("prepare_android_runner.time.sleep")
    @patch("prepare_android_runner.subprocess.run")
    def test_repeated_limit_fails(self, run, sleep):
        run.return_value = subprocess.CompletedProcess([], 1, self.limited)
        with self.assertRaises(subprocess.CalledProcessError):
            prepare()
        self.assertEqual(run.call_count, 2)
        sleep.assert_called_once()

    @patch("prepare_android_runner.subprocess.run")
    def test_other_failures_stop_immediately(self, run):
        for text in ["verification failed", self.limited.replace("429", "403"), self.limited.replace("repo.maven.apache.org", "other")]:
            run.reset_mock()
            run.return_value = subprocess.CompletedProcess([], 1, text)
            with self.assertRaises(subprocess.CalledProcessError):
                prepare()
            run.assert_called_once()

    def test_preparation_precedes_emulator(self):
        job = (Path(__file__).resolve().parents[2] / ".github/workflows/android.yml").read_text(
            encoding="utf-8").split("\n  android-tests:\n")[1]
        self.assertLess(job.index("prepare_android_runner.py"), job.index("android-emulator-runner@"))
        self.assertEqual(job.count(":app:createDebugAndroidTestCoverageReport"), 1)
