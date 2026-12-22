"""Repackage the verified Android wrapper with the entire rebuilt JNI stack."""
import argparse
import hashlib
import re
import subprocess
from pathlib import Path
from tempfile import TemporaryDirectory
from zipfile import ZipFile, ZipInfo, ZIP_DEFLATED

UPSTREAM_SHA = "bce5d6413a1a5ae3d7240033fbbc851ba3217d0a08d9769400e17a077f42cb2a"
MACHINES = {"arm64-v8a": (2, 183), "armeabi-v7a": (1, 40), "x86_64": (2, 62), "x86": (1, 3)}
MODULES = {"libpngx.so": "libpng", "libjpeg.so": "libjpeg",
           "libleptonica.so": "leptonica", "libtesseract.so": "tesseract"}


def validate_library(abi: str, name: str, data: bytes) -> None:
    bits, machine = MACHINES[abi]
    if data[:6] != b"\x7fELF" + bytes([bits, 1]) or int.from_bytes(data[18:20], "little") != machine:
        raise ValueError(f"Incorrect ELF architecture: {abi}/{name}")
    if name == "libpngx.so" and set(re.findall(rb"libpng version (\d+\.\d+\.\d+)", data)) != {b"1.6.59"}:
        raise ValueError(f"Unexpected libpng in {abi}")


def package(wrapper: Path, build: Path, strip: Path, output: Path) -> None:
    if hashlib.sha256(wrapper.read_bytes()).hexdigest() != UPSTREAM_SHA:
        raise ValueError("Unexpected upstream Tesseract4Android archive")
    output.parent.mkdir(exist_ok=True, parents=True)
    with TemporaryDirectory(dir=output.parent) as temp, ZipFile(wrapper) as original:
        target = Path(temp) / "rebuilt.aar"
        with ZipFile(target, "w") as archive:
            for name in sorted(original.namelist()):
                if name.startswith("jni/"):
                    continue
                archive.writestr(ZipInfo(name), original.read(name), compress_type=ZIP_DEFLATED)
            for abi in MACHINES:
                for name, module in MODULES.items():
                    source = build / abi / module / name
                    binary = Path(temp) / name
                    subprocess.run([str(strip), "--strip-unneeded", "-o", str(binary), str(source)], check=True)
                    data = binary.read_bytes()
                    validate_library(abi, name, data)
                    archive.writestr(ZipInfo(f"jni/{abi}/{name}"), data, compress_type=ZIP_DEFLATED)
        target.replace(output)
    print(hashlib.sha256(output.read_bytes()).hexdigest(), output)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    for arg in ("wrapper", "build", "strip", "output"):
        parser.add_argument(arg, type=Path)
    package(**vars(parser.parse_args()))
