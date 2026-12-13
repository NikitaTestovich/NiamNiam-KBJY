"""Read embedded version markers without executing native code."""
import argparse
import re
from zipfile import ZipFile

MARKERS = {
    "libpngx.so": rb"libpng version (\d+\.\d+\.\d+)",
    "libjpeg.so": rb"\x00(\d+[a-z]  \d+-[A-Za-z]+-\d{4})\x00",
    "libtesseract.so": rb"\x00(\d+\.\d+\.\d+)\x00",
    "libbarhopper_v3.so": rb"Blaze, release (blaze-[0-9.]+-[0-9]+)",
}


def inspect_native(apk):
    with ZipFile(apk) as archive:
        for entry in archive.infolist():
            match = re.fullmatch(r"lib/([^/]+)/([^/]+\.so)", entry.filename)
            if not match:
                continue
            abi, name = match.groups()
            pattern = MARKERS.get(name)
            versions = set(re.findall(pattern, archive.read(entry))) if pattern else set()
            marker = next(iter(versions)).decode("ascii") if len(versions) == 1 else "unknown"
            yield abi, name, marker


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk")
    args = parser.parse_args()
    rows = sorted(inspect_native(args.apk))
    for row in rows:
        print(*row)
    abis = {abi for abi, _, _ in rows}
    png = [row for row in rows if row[1] == "libpngx.so"]
    if not abis or len(png) != len(abis) or {a for a, _, _ in png} != abis:
        parser.error("Missing or duplicate libpngx.so. Inspect the new package layout manually.")
    markers = {version for _, _, version in png}
    if len(markers) != 1 or "unknown" in markers:
        parser.error("Check ambiguous or mismatched libpng versions manually.")
    version = tuple(map(int, markers.pop().split(".")))
    if (1, 6, 0) <= version < (1, 6, 51):
        parser.error("Version in CVE-2025-64720 range. Verify vendor fixes before release.")
    print("Check current advisories separately. Version markers alone do not prove safety.")


if __name__ == "__main__":
    main()
