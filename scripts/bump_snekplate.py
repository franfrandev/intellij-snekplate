"""Pin a Snekplate release: rewrite VERSION, the SHA256 map and the README.

    python3 scripts/bump_snekplate.py current
    python3 scripts/bump_snekplate.py VERSION DIR

`current` prints the pinned version. Otherwise DIR holds the release's .sha256 files,
named snekplate-vVERSION-TARGET.zip.sha256. The release must cover exactly the targets
already pinned, so a missing or new platform fails instead of shipping a partial pin.
"""

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
RELEASE = ROOT / "src/main/java/dev/franfran/snekplate/SnekplateRelease.java"
README = ROOT / "README.md"
SEMVER = r"\d+\.\d+\.\d+(?:-[0-9A-Za-z]+(?:\.[0-9A-Za-z]+)*)?"
VERSION = re.compile(r'(static final String VERSION = ")([^"]+)(";)')
ENTRY = re.compile(r'("([\w-]+)", ")([0-9a-f]{64})(")')


def current(source: str) -> str:
    match = VERSION.search(source)
    if not match:
        sys.exit(f"No VERSION in {RELEASE}")
    return match.group(2)


def checksums(version: str, folder: Path) -> dict[str, str]:
    name = re.compile(rf"snekplate-v{re.escape(version)}-([\w-]+)\.zip")
    sums = {}
    for file in sorted(folder.glob("*.sha256")):
        sha, archive = file.read_text(encoding="utf-8").split()
        match = name.fullmatch(archive.lstrip("*"))
        if not match or not re.fullmatch(r"[0-9a-f]{64}", sha):
            sys.exit(f"Unexpected checksum file {file.name}: {archive}")
        sums[match.group(1)] = sha
    return sums


def bump(version: str, folder: Path) -> None:
    if not re.fullmatch(SEMVER, version):
        sys.exit(f"Not a release version: {version}")
    source = RELEASE.read_text(encoding="utf-8")
    old = current(source)
    pinned = {m.group(2) for m in ENTRY.finditer(source)}
    sums = checksums(version, folder)
    if set(sums) != pinned:
        sys.exit(
            f"v{version} publishes {sorted(sums)}, but the plugin pins {sorted(pinned)}"
        )
    source = VERSION.sub(rf"\g<1>{version}\g<3>", source)
    source = source.replace(f"the v{old} release's", f"the v{version} release's")
    source = ENTRY.sub(lambda m: f"{m.group(1)}{sums[m.group(2)]}{m.group(4)}", source)
    RELEASE.write_text(source, encoding="utf-8")
    readme = README.read_text(encoding="utf-8")
    readme, n = re.subn(
        rf"Snekplate {SEMVER} release archive",
        f"Snekplate {version} release archive",
        readme,
    )
    if n != 1:
        sys.exit("README does not name the pinned release exactly once")
    README.write_text(readme, encoding="utf-8")
    print(f"Pinned Snekplate {version} (was {old}) for {len(sums)} targets")


if __name__ == "__main__":
    match sys.argv[1:]:
        case ["current"]:
            print(current(RELEASE.read_text(encoding="utf-8")))
        case [version, folder]:
            bump(version, Path(folder))
        case _:
            sys.exit(__doc__)
