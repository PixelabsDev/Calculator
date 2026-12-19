#!/usr/bin/env python3
"""Verify a GitHub release APK before publication and print its Android version code."""

import argparse
import os
import re
import subprocess
from pathlib import Path

PACKAGE = "com.aistudio.calculator.gtypxz"
# SHA-256 of the public certificate used by GitHub releases v19.1.0 through v19.17.0.
SIGNER = "e7883b057c20650b5293032a67f79a43a182a62984afb68f843b264f4d0d62da"


def verify(apk, tools):
    certs = subprocess.check_output(
        [tools / "apksigner", "verify", "--print-certs", apk], text=True
    )
    # Build Tools 37 labels certificates by signature scheme instead of signer number.
    signers = re.findall(
        r"^(?:Signer #\d+ |V\d+(?:\.\d+)? Signer(?: #\d+)?: )"
        r"certificate SHA-256 digest: ([0-9a-fA-F]{64})$",
        certs,
        re.M,
    )
    if {signer.lower() for signer in signers} != {SIGNER}:
        raise SystemExit(f"{apk}: unexpected signer. Restore the GitHub release keystore.")

    manifest = subprocess.check_output([tools / "aapt", "dump", "badging", apk], text=True)
    package = re.search(r"^package: name='([^']+)' versionCode='(\d+)'", manifest, re.M)
    if not package or package[1] != PACKAGE:
        raise SystemExit(f"{apk}: unexpected Android application ID")
    return int(package[2])


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk", type=Path)
    parser.add_argument("--previous", type=Path)
    parser.add_argument("--expected-code", type=int)
    args = parser.parse_args()
    sdk = Path(os.environ["ANDROID_HOME"]) / "build-tools"
    tools = max(
        (p for p in sdk.iterdir() if re.fullmatch(r"\d+\.\d+\.\d+", p.name)),
        key=lambda p: tuple(map(int, p.name.split("."))),
    )
    code = verify(args.apk, tools)
    if args.expected_code is not None and code != args.expected_code:
        raise SystemExit(f"Expected versionCode {args.expected_code}, got {code}")
    if args.previous and code <= verify(args.previous, tools):
        raise SystemExit("The new APK must have a higher versionCode than the published APK")
    print(code)
