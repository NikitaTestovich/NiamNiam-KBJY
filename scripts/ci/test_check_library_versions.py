import unittest
from unittest.mock import patch

from check_library_versions import declared, inspect, stable


class LibraryCheckTest(unittest.TestCase):
    def test_includes_local_ocr_wrapper_version_from_gradle_provider(self):
        import tomllib
        from check_library_versions import ANDROID
        build = (ANDROID / "app/build.gradle.kts").read_text(encoding="utf-8")
        catalog = tomllib.loads((ANDROID / "gradle/libs.versions.toml").read_text(encoding="utf-8"))
        self.assertIn("cz.adaptech.tesseract4android:tesseract4android", declared(build, catalog))

    def test_selects_numeric_stable_not_preview_or_lexicographic(self):
        xml = "<metadata><versioning><versions><version>2.9.9</version><version>2.10.0</version><version>3.0.0-rc01</version></versions></versioning></metadata>"
        self.assertEqual(stable(xml), "2.10.0")

    def test_ignores_unused_and_managed_aliases(self):
        catalog = {"libraries": {
            "test-one": {"module": "a:b", "version": {"ref": "one"}},
            "test-unused": {"module": "a:c", "version": {"ref": "one"}},
            "test-ui": {"module": "androidx.compose.ui:ui"}},
            "versions": {"one": "1.2", "kotlin": "2.2", "agp": "9.4"},
            "plugins": {"ksp": {"version": "2.3"}}}
        modules = declared('implementation(libs.test.one) implementation(libs.test.ui) implementation("x:y:1.0")', catalog)
        self.assertEqual(modules["a:b"], "1.2")
        self.assertEqual(modules["x:y"], "1.0")
        self.assertNotIn("a:c", modules)
        self.assertNotIn("androidx.compose.ui:ui", modules)

    @patch("check_library_versions.urllib.request.build_opener")
    def test_offline_never_claims_current(self, opener):
        opener.return_value.open.side_effect = TimeoutError()
        result = inspect(("cz.adaptech.tesseract4android:tesseract4android", "4.9.0"))
        self.assertIn("нет данных", result)
        self.assertIn("https://jitpack.io/", result)
