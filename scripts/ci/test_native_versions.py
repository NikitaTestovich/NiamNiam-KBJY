import io
import unittest
from contextlib import redirect_stderr, redirect_stdout
from tempfile import TemporaryDirectory
from pathlib import Path
from unittest.mock import patch
from zipfile import ZipFile

from native_versions import main


class NativeVersionTest(unittest.TestCase):
    def test_rejects_an_older_png_even_with_matching_abis(self):
        with self.assertRaises(SystemExit):
            self.run_report(["1.6.58", "1.6.58"])

    def run_report(self, versions):
        with TemporaryDirectory() as directory:
            apk = Path(directory) / "fixture.apk"
            with ZipFile(apk, "w") as archive:
                for abi, version in enumerate(versions):
                    archive.writestr(f"lib/abi{abi}/libother.so", b"")
                    if version:
                        archive.writestr(f"lib/abi{abi}/libpngx.so", f"libpng version {version}")
                archive.writestr("assets/ignored", "libpng version 1.6.1")
            out = io.StringIO()
            with patch("sys.argv", ["report", str(apk)]), redirect_stdout(out), redirect_stderr(out):
                main()
            return out.getvalue()

    def test_flags_affected_or_unverified_versions(self):
        for versions in [[], ["1.6.48"], ["1.6.51", None], ["1.6.51", "1.6.52"], ["missing"]]:
            with self.subTest(versions=versions), self.assertRaises(SystemExit) as error:
                self.run_report(versions)
            self.assertEqual(error.exception.code, 2)

    def test_reports_all_abis_and_unknown_modules(self):
        result = self.run_report(["1.6.59", "1.6.59"])
        self.assertEqual(result.count("libpngx.so 1.6.59"), 2)
        self.assertIn("libother.so unknown", result)
        self.assertNotIn("1.6.1", result)
