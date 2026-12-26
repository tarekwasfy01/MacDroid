#!/bin/bash
# Copyright (c) 2026 Tarek Wasfy
set -euo pipefail
root=$(cd "$(dirname "$0")/../.." && pwd)
go_bin="${GO_BIN:-go}"
mkdir -p "$root/build/local-mcp"
cd "$root/upstream/local-workspace-mcp"
CGO_ENABLED=0 GOOS=darwin GOARCH=arm64 "$go_bin" build -trimpath \
    -o "$root/build/local-mcp/workspace-mcp-darwin-arm64" .
