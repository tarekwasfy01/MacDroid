#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (c) 2026 Tarek Wasfy
"""Install the tested compiler subset from Apple's matching local Metal DMG."""
import argparse
import hashlib
import lzma
import struct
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


def unpack_pbzx(source, output):
    # Apple MobileAsset wraps a PBZX stream in an Apple Archive metadata record.
    header = source.read(65536)
    marker = next((i for i in range(len(header) - 8)
                   if header[i:i+4] == b"DATB" and header[i+8:i+12] == b"pbzx"), -1)
    if marker < 0:
        raise ValueError("Metal archive has no PBZX payload")
    remaining = struct.unpack_from("<I", header, marker + 4)[0]
    import io
    class Stream:
        def __init__(self, initial, rest):
            self.initial, self.rest = io.BytesIO(initial), rest
        def read(self, n):
            first = self.initial.read(n)
            return first + self.rest.read(n - len(first)) if len(first) < n else first
    stream = Stream(header[marker+12:], source)
    if len(stream.read(8)) != 8:
        raise ValueError("Truncated PBZX header")
    remaining -= 12
    while remaining:
        block = stream.read(16)
        if len(block) != 16:
            raise ValueError("Truncated PBZX header")
        _, length = struct.unpack(">QQ", block)
        if length > 64 * 1024 * 1024 or length + 16 > remaining:
            raise ValueError("Invalid PBZX chunk length")
        data = stream.read(length)
        if len(data) != length:
            raise ValueError("Truncated PBZX chunk")
        if data.startswith(b"\xfd7zXZ\x00"):
            data = lzma.decompress(data)
        output.write(data)
        remaining -= length + 16


def extract_archive(archive, key, directory):
    decrypt = subprocess.Popen(
        ["/usr/bin/aea", "decrypt", "-i", str(archive), "-key", str(key)],
        stdout=subprocess.PIPE)
    extract = subprocess.Popen(
        ["/usr/bin/aa", "extract", "-d", str(directory)], stdin=subprocess.PIPE)
    try:
        unpack_pbzx(decrypt.stdout, extract.stdin)
    finally:
        decrypt.stdout.close()
        extract.stdin.close()
        extract_status = extract.wait()
        decrypt_status = decrypt.wait()
    if decrypt_status or extract_status:
        raise RuntimeError("Apple archive decryption or extraction failed")
    images = list(Path(directory).rglob("*.dmg"))
    if len(images) != 1:
        raise ValueError("Expected exactly one Metal disk image")
    return images[0]


def install_archive(archive, key, sevenzip, developer, destination):
    with tempfile.TemporaryDirectory(dir=archive.parent) as temp:
        image = extract_archive(archive, key, temp)
        install(image, sevenzip, developer, destination)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    source = parser.add_mutually_exclusive_group(required=True)
    source.add_argument("--dmg", type=Path)
    source.add_argument("--aea", type=Path)
    parser.add_argument("--key", type=Path)
    parser.add_argument("--7zz", required=True, dest="sevenzip", type=Path)
    parser.add_argument("--xcode", type=Path, default=Path("/Applications/Xcode.app"))
    parser.add_argument("--destination", type=Path,
                        default=Path.home() / "Library/Developer/Toolchains/Metal.xctoolchain")
    args = parser.parse_args()
    if args.aea:
        if not args.key:
            parser.error("--key is required with --aea")
        install_archive(args.aea.resolve(), args.key.resolve(), args.sevenzip.resolve(),
                        args.xcode, args.destination)
    else:
        install(args.dmg.resolve(), args.sevenzip.resolve(), args.xcode, args.destination)
