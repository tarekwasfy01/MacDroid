#!/bin/bash
# Copyright (c) 2026 Tarek Wasfy
# SPDX-License-Identifier: GPL-3.0-or-later
# Run in the macOS guest. Download and verify Go, or install a staged version globally.
set -euo pipefail
version=${1:?Usage: prepare-go.sh 1.26.0 [--global]}
[[ "$version" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]] || { echo "Invalid Go version" >&2; exit 2; }
mode=${2:-}
[[ -z "$mode" || "$mode" == --global ]] || { echo "Unknown mode" >&2; exit 2; }
case "$(uname -m)" in
  arm64) arch=arm64 ;;
  x86_64) arch=amd64 ;;
  *) echo "Unsupported macOS architecture" >&2; exit 2 ;;
esac
[[ "$(uname -s)" == Darwin ]] || { echo "Run inside macOS" >&2; exit 2; }
base="$HOME/MacDroid/toolchains"
stage="$base/go$version"
if [[ "$mode" == --global ]]; then
  [[ -x "$stage/bin/go" ]] || { echo "Stage Go first: $stage" >&2; exit 1; }
  dest="/usr/local/go-$version"
  [[ ! -e "$dest" && ! -L "$dest" ]] || { echo "Destination already exists: $dest" >&2; exit 1; }
  for tool in go gofmt; do
    [[ ! -e "/usr/local/bin/$tool" && ! -L "/usr/local/bin/$tool" ]] || {
      echo "Existing /usr/local/bin/$tool; review before changing it" >&2; exit 1;
    }
  done
  sudo mkdir -p /usr/local/bin
  sudo /usr/bin/ditto "$stage" "$dest"
  sudo chown -R root:wheel "$dest"
  sudo chmod -R go-w "$dest"
  sudo ln -s "$dest/bin/go" /usr/local/bin/go
  sudo ln -s "$dest/bin/gofmt" /usr/local/bin/gofmt
  /usr/local/bin/go version
  echo "Global binaries installed. Staged copy retained at $stage"
  exit 0
fi
[[ ! -e "$stage" ]] || { echo "Already staged: $stage" >&2; exit 1; }
mkdir -p "$base"
tmp=$(mktemp -d "$base/.go-stage.XXXXXX")
trap 'rm -rf "$tmp"' EXIT
file="go$version.darwin-$arch.tar.gz"
curl --fail --location --retry 2 -o "$tmp/$file" "https://go.dev/dl/$file"
curl --fail --location --retry 2 -o "$tmp/releases.json" 'https://go.dev/dl/?mode=json&include=all'
python3 - "$tmp" "$file" "go$version" <<'PY'
import hashlib, json, pathlib, sys
directory, filename, version = pathlib.Path(sys.argv[1]), sys.argv[2], sys.argv[3]
releases = json.loads((directory / "releases.json").read_text())
expected = next(f["sha256"] for r in releases if r["version"] == version
                for f in r["files"] if f["filename"] == filename)
digest = hashlib.sha256()
with (directory / filename).open("rb") as f:
    for block in iter(lambda: f.read(1024 * 1024), b""):
        digest.update(block)
if digest.hexdigest() != expected:
    raise SystemExit("Go archive checksum mismatch")
PY
tar -xzf "$tmp/$file" -C "$tmp"
"$tmp/go/bin/go" version
mv "$tmp/go" "$stage"
echo "Staged at $stage"
