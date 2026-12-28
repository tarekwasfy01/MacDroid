#!/usr/bin/env python3
# Copyright (c) 2026 Tarek Wasfy
# SPDX-License-Identifier: GPL-3.0-or-later
"""Package the public skills-only variant without local MCP configuration."""
import argparse
import json
from pathlib import Path
import zipfile

root = Path(__file__).resolve().parent
parser = argparse.ArgumentParser()
parser.add_argument("--output", type=Path, required=True)
args = parser.parse_args()
manifest = json.loads((root / "plugin.json").read_text())
ui = manifest["extensions"]["com.openai"]["interface"]
assert len(ui["displayName"]) <= 30 and len(ui["shortDescription"]) <= 30
assert ui["category"] == "Developer Tools"
for field in ("websiteURL","supportURL","privacyPolicyURL","termsOfServiceURL"):
    assert ui[field].startswith("https://")
for field in ("logo","composerIcon"):
    assert (root / ui[field]).is_file()
args.output.parent.mkdir(parents=True, exist_ok=True)
with zipfile.ZipFile(args.output, "w", zipfile.ZIP_DEFLATED) as z:
    for name in ("plugin.json","LICENSE","assets","skills","knowledge"):
        p = root / name
        for f in ([p] if p.is_file() else sorted(p.rglob("*"))):
            if f.is_file() and not f.is_symlink() and f.name != ".DS_Store":
                z.write(f, Path("macdroid-control") / f.relative_to(root))
print(args.output)
