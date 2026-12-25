#!/bin/bash
# Copyright (c) 2026 Tarek Wasfy
set -euo pipefail
repo_root=$(cd "$(dirname "$0")/../.." && pwd)
work_dir=$(mktemp -d "${TMPDIR:-/tmp}/macdroid-xcodes-build.XXXXXX")
trap 'rm -rf "$work_dir"' EXIT
git clone --depth 1 --branch 2.2.1 https://github.com/XcodesOrg/xcodes.git "$work_dir/xcodes"
source_commit=$(git -C "$work_dir/xcodes" rev-parse HEAD)
if [[ "$source_commit" != "9002b35356345e109dc76d19a888c1157bb55783" ]]; then
    echo "Unexpected xcodes source revision: $source_commit" >&2
    exit 2
fi
git -C "$work_dir/xcodes" apply "$repo_root/upstream/xcodes/macdroid-login-diagnostics.patch"
git -C "$work_dir/xcodes" apply "$repo_root/upstream/xcodes/macdroid-ephemeral-keychain.patch"
git -C "$work_dir/xcodes" apply "$repo_root/upstream/xcodes/macdroid-widget-key.patch"
build_path="$work_dir/xcodes/.build-arm64"
swift package --package-path "$work_dir/xcodes" --scratch-path "$build_path" resolve
dependency="$build_path/checkouts/asynchttpnetworkservice"
if [[ ! -d "$dependency" ]]; then
    echo "Resolved AsyncHTTPNetworkService checkout missing: $dependency" >&2
    exit 2
fi
git -C "$dependency" apply "$repo_root/upstream/xcodes/asynchttp-transport-error.patch"
cp "$repo_root/upstream/xcodes/MacDroidTransport.swift" "$dependency/AsyncNetworkService/MacDroidTransport.swift"
python3 "$repo_root/tools/xcodes/configure-curl.py" "$dependency"
swift build --jobs 1 --triple arm64-apple-macosx26.0 --build-path "$build_path" \
    -c release --package-path "$work_dir/xcodes"
mkdir -p "$repo_root/app/assets"
rm -f "$repo_root/app/assets/xcodes-patched-arm64.zip"
(cd "$work_dir/xcodes/.build-arm64/release" &&
    /usr/bin/zip -q -9 "$repo_root/app/assets/xcodes-patched-arm64.zip" xcodes)
echo "Built ARM64 helper: $repo_root/app/assets/xcodes-patched-arm64.zip"
shasum -a 256 "$repo_root/app/assets/xcodes-patched-arm64.zip"
