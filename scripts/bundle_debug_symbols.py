"""Only publish native symbols supplied by AGP. Stripped runtime libraries are not symbols."""
from pathlib import Path
import sys
from zipfile import ZipFile, ZIP_DEFLATED


def extract(bundle):
    prefix = "BUNDLE-METADATA/com.android.tools.build.debugsymbols/"
    with ZipFile(bundle) as archive:
        paths = [p for p in archive.namelist() if p.startswith(prefix) and p.endswith((".sym", ".dbg"))]
        if not paths:
            print("No native debug symbols supplied by dependencies. R8 mapping is still published.")
            return
        with ZipFile(bundle.with_name("native-debug-symbols.zip"), "w", ZIP_DEFLATED) as symbols:
            for path in paths:
                symbols.writestr(path[len(prefix):], archive.read(path))


if __name__ == "__main__":
    extract(Path(sys.argv[1]))
