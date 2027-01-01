"""Verify the identity and contents of the APK prepared for GitHub Releases."""

import argparse
import json
import os
from pathlib import Path
import re
import subprocess
from zipfile import BadZipFile, ZipFile

from verify_public_files import LOCAL_FILE, inspect_content


CATALOG_KEY_ENTRY = "assets/catalog-public-key.txt"
CATALOG_KEY_SOURCE = Path(__file__).resolve().parents[2] / "android/app/src/main" / CATALOG_KEY_ENTRY
APPLICATION_ID = "com.niamniam.kbjy"
TEST_ASSETS = {"assets/basic-products-ru.tsv", "assets/prepared-dishes-ru.tsv", "assets/recipes-072.tsv"}
RELEASE_ABIS = {"arm64-v8a", "armeabi-v7a"}
CATALOG_INTAKE_URL = re.compile(r"https://script\.google\.com/macros/s/[A-Za-z0-9_-]{35,}/exec")
DEX_ENTRY = re.compile(r"classes(?:[0-9]+)?\.dex")


def verify_badging(badging: str, version_name: str, version_code: int) -> None:
    lines = badging.splitlines()
    package_lines = [line for line in lines if line.startswith("package:")]
    if len(package_lines) != 1:
        raise ValueError("Missing or ambiguous APK manifest identity")
    identity = dict(re.findall(r"\b(name|versionCode|versionName)='([^']*)'", package_lines[0]))
    expected = {"name": APPLICATION_ID, "versionName": version_name, "versionCode": str(version_code)}
    if identity != expected:
        raise ValueError("APK package or version does not match the release inputs")
    if any(line.startswith("application-debuggable") for line in lines):
        raise ValueError("Release APK is debuggable")


def verify_notices(archive: ZipFile) -> None:
    directory = CATALOG_KEY_SOURCE.parent / "licenses"
    expected = {"assets/licenses/" + path.name: path for path in directory.glob("*.txt")}
    actual = [entry.filename for entry in archive.infolist()
              if not entry.is_dir() and entry.filename.startswith("assets/licenses/")]
    if not expected or sorted(actual) != sorted(expected):
        raise ValueError("APK notice files are missing, duplicated or unexpected")
    for name, source in expected.items():
        original = source.read_bytes().replace(b"\r\n", b"\n")
        if not original.strip() or archive.read(name).replace(b"\r\n", b"\n") != original:
            raise ValueError(f"APK notice differs from the original: {source.name}")


def verify_archive(path: Path, *, catalog_intake_url: str = "") -> None:
    if catalog_intake_url and not CATALOG_INTAKE_URL.fullmatch(catalog_intake_url):
        raise ValueError("Invalid catalog intake URL configuration")
    # DEX strings end in a zero byte. Match the configured string through its
    # terminator so a different path or a query string is still flagged.
    configured_string = catalog_intake_url.encode("ascii") + b"\x00" if catalog_intake_url else None
    found_catalog_intake = False
    with ZipFile(path) as archive:
        damaged = archive.testzip()
        if damaged is not None:
            raise ValueError(f"Corrupt APK entry: {json.dumps(damaged)}")
        if archive.namelist().count(CATALOG_KEY_ENTRY) != 1:
            raise ValueError("APK must contain exactly one catalog public key")
        expected_key = CATALOG_KEY_SOURCE.read_bytes().strip()
        if not expected_key or archive.read(CATALOG_KEY_ENTRY).strip() != expected_key:
            raise ValueError("APK catalog public key differs from the build source")
        verify_notices(archive)
        abis = set()
        for entry in archive.infolist():
            name = entry.filename
            library = re.fullmatch(r"lib/([^/]+)/[^/]+\.so", name)
            if library:
                abis.add(library.group(1))
            if name.startswith("assets/ocr/") or name in TEST_ASSETS or LOCAL_FILE.search(name):
                raise ValueError(f"Unexpected APK entry: {json.dumps(name)}")
            if not entry.is_dir() and (name.startswith("assets/") or name.endswith(".dex")):
                payload = archive.read(entry)
                if configured_string and DEX_ENTRY.fullmatch(name) and configured_string in payload:
                    found_catalog_intake = True
                    payload = payload.replace(configured_string, b"\x00")
                findings = inspect_content(payload)
                if findings:
                    rules = ", ".join(rule for rule, _ in findings)
                    raise ValueError(f"Unexpected {rules} in APK entry {json.dumps(name)}")
        if abis != RELEASE_ABIS:
            raise ValueError(f"APK native ABIs must be {sorted(RELEASE_ABIS)}, found {sorted(abis)}")
    if configured_string and not found_catalog_intake:
        raise ValueError("APK is missing the configured catalog intake URL")


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk", type=Path)
    parser.add_argument("--aapt2", type=Path, required=True)
    parser.add_argument("--version-name", required=True)
    parser.add_argument("--version-code", type=int, required=True)
    args = parser.parse_args()
    try:
        if args.apk.name != f"niamniam-kbjy-vc{args.version_code}.apk":
            raise ValueError("APK filename does not match the release version code")
        badging = subprocess.check_output(
            [str(args.aapt2), "dump", "badging", str(args.apk)], encoding="utf-8"
        )
        verify_badging(badging, args.version_name, args.version_code)
        verify_archive(args.apk, catalog_intake_url=os.environ.get("CATALOG_INTAKE_URL", ""))
    except (OSError, ValueError, BadZipFile, subprocess.CalledProcessError) as error:
        parser.exit(1, f"Release APK verification failed: {error}\n")
    print(f"Verified {APPLICATION_ID} {args.version_name} (versionCode {args.version_code}).")


if __name__ == "__main__":
    main()
