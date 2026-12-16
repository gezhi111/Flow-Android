"""Check the unsigned contents of a Flow Android phone APK against the project."""
from hashlib import sha256
from pathlib import Path
import sys
from zipfile import ZipFile


def verify(path):
    root = Path(__file__).resolve().parents[1]
    native = {}
    for line in (root / "SHA256SUMS").read_text().splitlines():
        digest, name = line.split()
        if name.startswith("lib/arm64-v8a/"):
            native[name] = digest
    if set(native) != {"lib/arm64-v8a/libhev-socks5-tunnel.so", "lib/arm64-v8a/libmihomo.so"}:
        raise ValueError("Missing or unexpected ARM64 checksum entries")
    assets = {"assets/Apache.txt", "assets/GPL.txt", "assets/HEV.txt"}
    required = {"AndroidManifest.xml", "classes.dex", "resources.arsc", "res/drawable/mark.xml"}
    required.update(assets, native)
    signatures = {"META-INF/FLOW.SF", "META-INF/FLOW.RSA", "META-INF/MANIFEST.MF"}
    with ZipFile(path) as apk:
        names = apk.namelist()
        if len(names) != len(set(names)):
            raise ValueError("Duplicate APK entry")
        if set(names) - signatures != required:
            raise ValueError("APK file list changed. Review packaged files before release.")
        if apk.testzip() is not None or any(apk.getinfo(n).file_size == 0 for n in required):
            raise ValueError("Corrupt or empty APK entry")
        for name in assets:
            if apk.read(name) != (root / name).read_bytes():
                raise ValueError("License text mismatch")
        for name, digest in native.items():
            if sha256(apk.read(name)).hexdigest() != digest:
                raise ValueError("Native binary checksum mismatch")


if __name__ == "__main__":
    verify(sys.argv[1])
    print("APK file list, licenses and ARM64 checksums passed")
