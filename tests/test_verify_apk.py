"""Exercise the package checks using a synthetic in-memory fixture."""
from io import BytesIO
from pathlib import Path
import unittest
from zipfile import ZipFile, ZIP_STORED

from verify_apk import verify


class PackageTest(unittest.TestCase):
    def package(self, changes):
        root = Path(__file__).resolve().parents[1]
        files = {n: b"fixture" for n in (
            "AndroidManifest.xml", "classes.dex", "resources.arsc", "res/drawable/mark.xml"
        )}
        for name in ("assets/Apache.txt", "assets/GPL.txt", "assets/HEV.txt",
                     "lib/arm64-v8a/libmihomo.so", "lib/arm64-v8a/libhev-socks5-tunnel.so"):
            files[name] = (root / name).read_bytes()
        files.update(changes)
        data = BytesIO()
        with ZipFile(data, "w", ZIP_STORED) as apk:
            for name, content in files.items():
                if content is not None:
                    apk.writestr(name, content)
        return data

    def test_expected_files(self):
        verify(self.package({}))

    def test_unexpected_or_modified_content(self):
        for change, reason in [
            ({"assets/config.yaml": b"dummy"}, "file list"),
            ({"assets/HEV.txt": None}, "file list"),
            ({"classes.dex": b""}, "empty"),
            ({"assets/GPL.txt": b"changed"}, "License"),
            ({"lib/arm64-v8a/libmihomo.so": b"changed"}, "checksum"),
        ]:
            with self.subTest(change=change), self.assertRaisesRegex(ValueError, reason):
                verify(self.package(change))


if __name__ == "__main__":
    unittest.main()
