"""Create a CycloneDX component inventory from the resolved release artifacts."""
import json
from pathlib import Path
from urllib.parse import quote


def inventory(lines):
    components = []
    for line in lines:
        group, name, version = line.strip().split(":")
        if not all((group, name, version)) or version == "FAILED":
            raise ValueError("Invalid release module")
        purl = f"pkg:maven/{quote(group)}/{quote(name)}@{quote(version)}"
        components.append(dict(type="library", group=group, name=name, version=version, purl=purl))
    if not components:
        raise ValueError("Empty release inventory")
    return dict(bomFormat="CycloneDX", specVersion="1.5", version=1, components=components)


if __name__ == "__main__":
    folder = Path("build/reports/sbom")
    sbom = inventory((folder / "dependencies-sbom.txt").read_text().splitlines())
    (folder / "release.cdx.json").write_text(json.dumps(sbom, indent=2) + "\n")
    print(f"Resolved {len(sbom['components'])} release modules")
