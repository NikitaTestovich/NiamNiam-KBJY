from pathlib import Path
import tempfile
import unittest
from zipfile import ZipFile

from verify_release_apk import verify_archive, verify_badging


KEY_ENTRY = "assets/catalog-public-key.txt"
KEY = (Path(__file__).resolve().parents[2] / "android/app/src/main" / KEY_ENTRY).read_bytes()
NOTICES = {
    "assets/licenses/" + path.name: path.read_bytes()
    for path in (Path(__file__).resolve().parents[2] / "android/app/src/main/assets/licenses").glob("*.txt")
}


BADGING = "package: name='com.niamniam.kbjy' versionCode='1' versionName='0.5' compileSdkVersion='37'\n"
ARM_LIBRARIES = {
    "lib/arm64-v8a/libscanner.so": b"arm64 library",
    "lib/armeabi-v7a/libscanner.so": b"arm library",
}


class VerifyReleaseApkTest(unittest.TestCase):
    def apk(self, files: dict[str, bytes | None], *, include_key=True) -> Path:
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        path = Path(directory.name) / "niamniam-kbjy-vc1.apk"
        with ZipFile(path, "w") as archive:
            archive.writestr("AndroidManifest.xml", b"compiled manifest")
            archive.writestr("classes.dex", b"code")
            if include_key and KEY_ENTRY not in files:
                archive.writestr(KEY_ENTRY, KEY)
            for name, value in (ARM_LIBRARIES | NOTICES | files).items():
                if value is not None:
                    archive.writestr(name, value)
        return path

    def test_badging_matches_the_publish_inputs(self):
        verify_badging(BADGING, "0.5", 1)
        for badging in (
            "",
            BADGING.replace("com.niamniam.kbjy", "com.niamniam.kbjy.devicetest"),
            BADGING.replace("versionCode='1'", "versionCode='2'"),
            BADGING.replace("versionName='0.5'", "versionName='0.6'"),
            BADGING + "application-debuggable\n",
        ):
            with self.subTest(badging=badging), self.assertRaises(ValueError):
                verify_badging(badging, "0.5", 1)

    def test_clean_archive_allows_offline_models_and_licenses(self):
        verify_archive(self.apk({"assets/tessdata/rus.traineddata": b"\x00model",
                                 "assets/licenses/Apache-2.0.txt": NOTICES["assets/licenses/Apache-2.0.txt"]
                                 .replace(b"\r\n", b"\n").replace(b"\n", b"\r\n")}))

    def test_notice_files_are_complete_and_unique(self):
        name = "assets/licenses/Google-SDK-notices.txt"
        for value in (None, b"", NOTICES[name][:-100]):
            with self.subTest(size=len(value or b"")), self.assertRaisesRegex(ValueError, "notice"):
                verify_archive(self.apk({name: value}))
        with self.assertRaisesRegex(ValueError, "notice"):
            verify_archive(self.apk({"assets/licenses/old.txt": b"extra"}))
        path = self.apk({})
        with ZipFile(path, "a") as archive, self.assertWarns(UserWarning):
            archive.writestr(name, NOTICES[name])
        with self.assertRaisesRegex(ValueError, "notice"):
            verify_archive(path)

    def test_catalog_key_must_match_the_build_source(self):
        verify_archive(self.apk({KEY_ENTRY: KEY.strip() + b"\r\n"}))
        for path in (self.apk({}, include_key=False), self.apk({KEY_ENTRY: b"wrong"})):
            with self.subTest(path=path), self.assertRaisesRegex(ValueError, "catalog public key"):
                verify_archive(path)

    def test_duplicate_catalog_keys_are_ambiguous(self):
        path = self.apk({})
        with ZipFile(path, "a") as archive, self.assertWarns(UserWarning):
            archive.writestr(KEY_ENTRY, KEY)
        with self.assertRaisesRegex(ValueError, "catalog public key"):
            verify_archive(path)

    def test_archive_rejects_extra_native_abi(self):
        with self.assertRaisesRegex(ValueError, "APK native ABIs"):
            verify_archive(self.apk({"lib/x86_64/libscanner.so": b"x86 library"}))

    def test_archive_requires_both_arm_abis(self):
        with self.assertRaisesRegex(ValueError, "APK native ABIs"):
            verify_archive(self.apk({"lib/armeabi-v7a/libscanner.so": None}))

    def test_archive_rejects_test_or_private_payload(self):
        for name in ("assets/ocr/label.png", "assets/basic-products-ru.tsv", "assets/diary.sqlite-wal"):
            with self.subTest(name=name), self.assertRaisesRegex(ValueError, "Unexpected APK entry"):
                verify_archive(self.apk({name: b"local data"}))

    def test_archive_rejects_embedded_endpoint_without_showing_it(self):
        endpoint = b"https://script.google.com/macros/s/" + b"x" * 40 + b"/exec"
        with self.assertRaisesRegex(ValueError, "apps-script-deployment") as failed:
            verify_archive(self.apk({"classes2.dex": b"\x00" + endpoint}))
        self.assertNotIn(endpoint.decode(), str(failed.exception))

    def test_archive_allows_configured_catalog_endpoint_in_dex(self):
        endpoint = "https://script.google.com/macros/s/" + "x" * 40 + "/exec"
        dex = b"\x00" + endpoint.encode() + b"\x00"
        verify_archive(self.apk({"classes2.dex": dex}), catalog_intake_url=endpoint)

    def test_archive_rejects_other_endpoints_and_secrets_alongside_configured_endpoint(self):
        endpoint = "https://script.google.com/macros/s/" + "x" * 40 + "/exec"
        approved_dex = b"\x00" + endpoint.encode() + b"\x00"
        for payload, rule in (
            (endpoint.encode().replace(b"x" * 40, b"y" * 40), "apps-script-deployment"),
            (endpoint.encode() + b"?unknown=query", "apps-script-deployment"),
            (b"-----BEGIN " + b"PRIVATE KEY-----", "private-key"),
        ):
            with self.subTest(rule=rule), self.assertRaisesRegex(ValueError, rule):
                verify_archive(
                    self.apk({"classes2.dex": approved_dex + payload + b"\x00"}),
                    catalog_intake_url=endpoint,
                )
        with self.assertRaisesRegex(ValueError, "apps-script-deployment"):
            verify_archive(
                self.apk({"classes2.dex": approved_dex, "assets/other.txt": endpoint.encode()}),
                catalog_intake_url=endpoint,
            )

    def test_archive_requires_the_configured_endpoint_in_dex(self):
        endpoint = "https://script.google.com/macros/s/" + "x" * 40 + "/exec"
        with self.assertRaisesRegex(ValueError, "missing the configured catalog intake"):
            verify_archive(self.apk({}), catalog_intake_url=endpoint)
        with self.assertRaisesRegex(ValueError, "Invalid catalog intake URL"):
            verify_archive(self.apk({}), catalog_intake_url="https://elsewhere.example/exec")

    def test_archive_rejects_damaged_payload(self):
        path = self.apk({})
        path.write_bytes(path.read_bytes().replace(b"code", b"fail", 1))
        with self.assertRaisesRegex(ValueError, "Corrupt APK entry"):
            verify_archive(path)
