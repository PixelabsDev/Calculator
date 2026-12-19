"""Release checks with no private signing material or network access."""

import runpy
import unittest
from pathlib import Path
from unittest.mock import patch

SCRIPTS = Path(__file__).parent
version_code = runpy.run_path(str(SCRIPTS / "compute-version.py"))["compute_version_code"]
apk = runpy.run_path(str(SCRIPTS / "verify-apk.py"))


class ReleaseTest(unittest.TestCase):
    def test_code_exceeds_local_and_published_versions(self):
        self.assertEqual(version_code("19.18.0", 104), 191800)
        self.assertEqual(version_code("19.18.0", 200000), 200001)
        self.assertEqual(version_code("19.9.2", 72), 190903)
        self.assertEqual(version_code("19.18.0", 191700, "191805"), 191805)

    def test_invalid_or_non_increasing_override_fails(self):
        for value in ("191700", "104", "invalid", "2100000001"):
            with self.subTest(value=value), self.assertRaises(ValueError):
                version_code("19.18.0", 191700, value)

    def test_signer_formats_from_build_tools_36_and_37(self):
        for prefix in ("Signer #1 ", "V3.0 Signer: "):
            with self.subTest(prefix=prefix):
                with patch("subprocess.check_output", side_effect=[
                    f"{prefix}certificate SHA-256 digest: {apk['SIGNER']}",
                    f"package: name='{apk['PACKAGE']}' versionCode='104'",
                ]):
                    self.assertEqual(apk["verify"](Path("candidate.apk"), Path("tools")), 104)

    def test_unexpected_signer_or_package_fails(self):
        for signer, package in (("0" * 64, apk["PACKAGE"]), (apk["SIGNER"], "other.app")):
            with self.subTest(signer=signer, package=package), self.assertRaises(SystemExit):
                with patch("subprocess.check_output", side_effect=[
                    f"Signer #1 certificate SHA-256 digest: {signer}",
                    f"package: name='{package}' versionCode='105'",
                ]):
                    apk["verify"](Path("candidate.apk"), Path("tools"))
