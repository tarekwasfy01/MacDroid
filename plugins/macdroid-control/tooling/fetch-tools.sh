#!/bin/sh
# Copyright (c) 2026 Tarek Wasfy
# SPDX-License-Identifier: GPL-3.0-or-later
set -eu
destination=${1:?Usage: fetch-tools.sh NEW_DIRECTORY}
mkdir -p "$destination"
gh release download v5.2 --repo Genymobile/scrcpy --dir "$destination" --pattern 'scrcpy-*' --pattern SHA256SUMS.txt
printf '%s\n' 'Downloaded official assets. prepare.py verifies pinned SHA-256 values before packaging.'
