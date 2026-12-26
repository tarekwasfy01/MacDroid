#!/bin/bash
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (c) 2026 Tarek Wasfy
set -euo pipefail
root=$(cd "$(dirname "$0")/../.." && pwd)
go_bin="${GO_BIN:-go}"
mkdir -p "$root/build/guest-worker"
cd "$root/tools/guest-worker"
CGO_ENABLED=0 GOOS=darwin GOARCH=arm64 "$go_bin" build -trimpath \
    -o "$root/build/guest-worker/guest-worker-darwin-arm64" .
