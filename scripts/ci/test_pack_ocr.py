import unittest
from pack_ocr import validate_library


class NativePackageTest(unittest.TestCase):
    def test_requires_matching_architecture_and_version(self):
        prefix = b"\x7fELF\x02\x01" + bytes(12) + b"\xb7\x00"
        image = prefix + b"libpng version 1.6.59\n"
        validate_library("arm64-v8a", "libpngx.so", image)
        for abi, data in [("x86_64", image), ("armeabi-v7a", image),
                          ("arm64-v8a", prefix + b"libpng version 1.6.48"),
                          ("arm64-v8a", image + b"libpng version 1.6.48"),
                          ("arm64-v8a", b"not ELF")]:
            with self.subTest(abi=abi, data=data), self.assertRaises(ValueError):
                validate_library(abi, "libpngx.so", data)

    def test_replaces_all_native_files_but_keeps_classes_and_rejects_wrong_input(self):
        import hashlib
        from pathlib import Path
        from tempfile import TemporaryDirectory
        from unittest.mock import patch
        from zipfile import ZipFile
        from pack_ocr import package, MACHINES, MODULES

        with TemporaryDirectory() as directory:
            root = Path(directory)
            wrapper, output = root / "input.aar", root / "out.aar"
            with ZipFile(wrapper, "w") as archive:
                archive.writestr("classes.jar", b"wrapper")
                archive.writestr("jni/stale/libpngx.so", b"old")
            with self.assertRaises(ValueError):
                package(wrapper, root, Path("strip"), output)
            self.assertFalse(output.exists())
            expected = {"classes.jar": b"wrapper"}
            for abi, (bits, machine) in MACHINES.items():
                for name, module in MODULES.items():
                    path = root / abi / module / name
                    path.parent.mkdir(parents=True, exist_ok=True)
                    data = b"\x7fELF" + bytes([bits, 1]) + bytes(12) + machine.to_bytes(2, "little")
                    if name == "libpngx.so":
                        data += b"libpng version 1.6.59"
                    path.write_bytes(data)
                    expected[f"jni/{abi}/{name}"] = data

            def fake_strip(command, check):
                self.assertTrue(check)
                Path(command[-2]).write_bytes(Path(command[-1]).read_bytes())

            with patch("pack_ocr.UPSTREAM_SHA", hashlib.sha256(wrapper.read_bytes()).hexdigest()), \
                    patch("pack_ocr.subprocess.run", side_effect=fake_strip):
                package(wrapper, root, Path("strip"), output)
                with ZipFile(output) as archive:
                    self.assertEqual(expected, {n: archive.read(n) for n in archive.namelist()})
                initial = output.read_bytes()
                package(wrapper, root, Path("strip"), output)
                self.assertEqual(output.read_bytes(), initial)
