"""Verify native metadata in the actual upload bundle before publishing."""
from pathlib import Path
import re
import subprocess
import sys
from tempfile import TemporaryDirectory
from zipfile import ZipFile, ZIP_DEFLATED


def build_id(file):
    notes = subprocess.check_output(["readelf", "-n", file], text=True)
    match = re.search(r"Build ID: ([0-9a-f]+)", notes)
    if not match:
        raise ValueError(f"No build ID for {file}")
    return match[1]


def extract(bundle):
    prefix = "BUNDLE-METADATA/com.android.tools.build.debugsymbols/"
    with ZipFile(bundle) as archive, TemporaryDirectory() as tmp:
        names = set(archive.namelist())
        libs = sorted(p for p in names if re.fullmatch(r"[^/]+/lib/[^/]+/[^/]+\.so", p))
        verified = {}
        for lib in libs:
            key = lib.split("/", 2)[2]
            path = prefix + key + ".dbg"
            if path not in names:
                raise ValueError(f"Missing FULL debug symbols for {key}")
            runtime = Path(tmp) / "runtime.so"
            debug = Path(tmp) / "symbols.dbg"
            runtime.write_bytes(archive.read(lib))
            debug.write_bytes(archive.read(path))
            sections = subprocess.check_output(["readelf", "-SW", debug], text=True)
            if ".debug_info" not in sections or build_id(runtime) != build_id(debug):
                raise ValueError(f"Invalid or mismatched symbols for {key}")
            verified[key + ".dbg"] = debug.read_bytes()
            print(f"Verified {key} with build ID {build_id(runtime)}")
        if verified:
            with ZipFile(bundle.with_name("native-debug-symbols.zip"), "w", ZIP_DEFLATED) as symbols:
                for name, data in verified.items():
                    symbols.writestr(name, data)


if __name__ == "__main__":
    extract(Path(sys.argv[1]))
