#!/usr/bin/env bash
# Same checks on pull requests and on the unsigned inputs to a release.
set -euo pipefail
./gradlew :app:releaseInventory
python3 scripts/release-sbom.py
tools=$(mktemp -d)
download() {
  curl --retry 3 -fsSL "$1" -o "$tools/$2.tar.gz"
  echo "$3  $tools/$2.tar.gz" | sha256sum -c -
  tar -xzf "$tools/$2.tar.gz" -C "$tools" "$2"
}
download https://github.com/gitleaks/gitleaks/releases/download/v8.24.0/gitleaks_8.24.0_linux_x64.tar.gz gitleaks cb49b7de5ee986510fe8666ca0273a6cc15eb82571f2f14832c9e8920751f3a4
"$tools/gitleaks" git --redact --exit-code=1 .
download https://github.com/aquasecurity/trivy/releases/download/v0.77.0/trivy_0.77.0_Linux-64bit.tar.gz trivy c9504e6ff8184b91e8e7266c84ad8538f76347f1e5488e07cb083855883cd9a6
"$tools/trivy" sbom --severity HIGH,CRITICAL --format json --list-all-pkgs \
  --output "$tools/report.json" build/reports/sbom/release.cdx.json
jq -e '[.Results[]?.Packages[]?] | length > 0' "$tools/report.json"
jq -r '.Results[]?.Vulnerabilities[]? | [.PkgName, .VulnerabilityID, .Severity, .FixedVersion] | @tsv' "$tools/report.json"
jq -e '[.Results[]?.Vulnerabilities[]?] | length == 0' "$tools/report.json"
