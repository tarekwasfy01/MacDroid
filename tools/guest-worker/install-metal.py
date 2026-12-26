#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (c) 2026 Tarek Wasfy
"""Install the tested compiler subset from Apple's matching local Metal DMG."""
import argparse
import hashlib
import os
from pathlib import Path
import plistlib
import shutil
import subprocess
import tempfile

SHA256 = "013a6802befb40365dc2469928bf2c35d9dab90321f3393035368d01d466d2db"
IDENTIFIER = "com.apple.dt.toolchain.Metal.32023.925.10"


def install(dmg, sevenzip, developer, destination):
    with (developer / "Contents/version.plist").open("rb") as f:
        if plistlib.load(f).get("ProductBuildVersion") != "27C47":
            raise ValueError("This fallback requires Xcode build 27C47")
    digest = hashlib.sha256()
    with dmg.open("rb") as f:
        for chunk in iter(lambda: f.read(1024 * 1024), b""):
            digest.update(chunk)
    if digest.hexdigest() != SHA256:
        raise ValueError("Metal DMG checksum does not match the tested Apple asset")
    if destination.exists():
        raise FileExistsError("Destination exists; preserve or remove it explicitly")
    destination.parent.mkdir(parents=True, exist_ok=True)
    prefix = "Metal.xctoolchain/"
    version = prefix + "usr/metal/32023/"
    paths = [prefix + "ToolchainInfo.plist", version + "bin/metal",
             version + "bin/air-lld", version + "lib/metalfe",
             version + "lib/clang"]
    with tempfile.TemporaryDirectory(dir=destination.parent) as temp:
        subprocess.run([str(sevenzip), "x", str(dmg), "-y", "-o" + temp, *paths],
                       check=True, stdout=subprocess.DEVNULL)
        toolchain = Path(temp) / "Metal.xctoolchain"
        with (toolchain / "ToolchainInfo.plist").open("rb") as f:
            if plistlib.load(f).get("Identifier") != IDENTIFIER:
                raise ValueError("Unexpected Metal toolchain identifier")
        binary_dir = toolchain / "usr/bin"
        binary_dir.mkdir(parents=True)
        for name, target in {"metal": "../metal/32023/bin/metal",
                             "air-lld": "../metal/32023/bin/air-lld",
                             "metallib": "../metal/32023/bin/air-lld"}.items():
            (binary_dir / name).symlink_to(target)
        subprocess.run([str(binary_dir / "metal"), "-v"], check=True,
                       stdout=subprocess.DEVNULL)
        os.rename(toolchain, destination)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--dmg", required=True, type=Path)
    parser.add_argument("--7zz", required=True, dest="sevenzip", type=Path)
    parser.add_argument("--xcode", type=Path, default=Path("/Applications/Xcode.app"))
    parser.add_argument("--destination", type=Path,
                        default=Path.home() / "Library/Developer/Toolchains/Metal.xctoolchain")
    args = parser.parse_args()
    install(args.dmg.resolve(), args.sevenzip.resolve(), args.xcode, args.destination)
