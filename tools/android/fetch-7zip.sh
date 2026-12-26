#!/bin/bash
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (c) 2026 Tarek Wasfy
set -euo pipefail
root=$(cd "$(dirname "$0")/../.." && pwd)
dest="$root/build/deps/7zip"
binary_hash=56cf8eb2fdc6f9c0ac5d7a3cd238505814ac8ed6b88a7c64a7e3256036252c60
archive_hash=b6f17920b4240940461dac8ef4009891881ac44d2a5ead625ede2ec8472185dd
if [[ -f "$dest/7zz" ]] && echo "$binary_hash  $dest/7zz" | shasum -a 256 -c -s; then exit 0; fi
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
curl --fail --location --retry 3 https://github.com/ip7z/7zip/releases/download/26.06/7z2606-mac.tar.xz -o "$tmp/7zip.tar.xz"
echo "$archive_hash  $tmp/7zip.tar.xz" | shasum -a 256 -c -
tar -xJf "$tmp/7zip.tar.xz" -C "$tmp" 7zz
echo "$binary_hash  $tmp/7zz" | shasum -a 256 -c -
mkdir -p "$dest"
cp "$tmp/7zz" "$dest/7zz"
chmod 755 "$dest/7zz"
