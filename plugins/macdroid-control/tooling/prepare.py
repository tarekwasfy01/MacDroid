#!/usr/bin/env python3
# Copyright (c) 2026 Tarek Wasfy
# SPDX-License-Identifier: GPL-3.0-or-later
"""Build a self-contained local plugin ZIP from allowlisted source and optional upstream assets."""
import argparse
import hashlib
import json
from pathlib import Path
import shutil
import subprocess
import tempfile
import zipfile

PLUGIN = Path(__file__).resolve().parents[1]
REPO = PLUGIN.parents[1]
ASSETS = ["scrcpy-linux-x86_64-v5.2.tar.gz", "scrcpy-macos-aarch64-v5.2.tar.gz",
          "scrcpy-macos-x86_64-v5.2.tar.gz", "scrcpy-win32-v5.2.zip",
          "scrcpy-win64-v5.2.zip", "scrcpy-winarm64-v5.2.zip", "scrcpy-server-v5.2"]
PINNED = {
"scrcpy-linux-x86_64-v5.2.tar.gz":"b5a13b73dd82d39dd2816b68e28c2f1ef8944d116b29b21b7f0ffd4cda174a9d",
"scrcpy-macos-aarch64-v5.2.tar.gz":"d17e8898825532316eb8b15fb1cd2a2c23059d621b1d5ff5918469c7b2ecf454",
"scrcpy-macos-x86_64-v5.2.tar.gz":"52abe47b42f851d0514c123fee6973e7973603a4f9fa61edadc77aac710daecc",
"scrcpy-win32-v5.2.zip":"4b2b02cf94ff2d8357bd68def2316c613c68ec0229612bbce76253c246129a56",
"scrcpy-win64-v5.2.zip":"f5f70ed1f7fa09577f1b6d79743623bfd52f325c5e4d3c37eec6771d8234e0fa",
"scrcpy-winarm64-v5.2.zip":"c29af4472dc33d1258188de00f576f8237b654a14e32593b04552bfa3b6c97d4",
"scrcpy-server-v5.2":"24c077cb675b72adfa759e9d46a561585201a999fba172e196de85c71aae7e56"}
SOURCE_URL = "https://github.com/Genymobile/scrcpy/releases/tag/v5.2"

def tracked(prefix):
    output = subprocess.check_output(["git","-C",str(REPO),"ls-files","-z","--",prefix])
    return [REPO / p for p in output.decode().split("\0") if p]

def index():
    entries = []
    groups = ["docs/development","docs/architecture","docs/testing/evidence","docs/releases",
              "tools/cli","tools/remote-desktop","tools/guest-probes","examples/workflows","fixtures/xcode"]
    for group in groups:
        for path in tracked(group):
            if path.suffix.lower() not in (".md",".json",".py",".swift",".sh",".java",".c",".h",".xcscheme") and not path.name.startswith("macdroid"):
                continue
            if not path.is_file() or path.is_symlink(): continue
            rel = path.relative_to(REPO).as_posix()
            try: lines = path.read_text().splitlines()
            except (UnicodeError,OSError): continue
            for n in range(0,len(lines),70):
                snippet = "\n".join(lines[n:n+70])[:9000]
                entries.append({"title":rel,"path":rel,"line":n+1,"text":snippet,
                  "url":"https://github.com/tarekwasfy01/MacDroid---Xcode-27-Runner-on-Android/blob/main/"+rel+"#L"+str(n+1)})
    app = {
      "BuildProvider.java": "Content Provider RPC actions, upload commit and build dispatch",
      "NetworkBuildService.java": "Paired HTTPS service and network access",
      "GuestBuildWorker.java": "Guest build worker startup and bootstrap",
      "WorkflowService.java": "Android saved workflow validation and execution",
      "WorkflowActivity.java": "Android workflow UI",
    }
    for filename, description in app.items():
        path = "app/src/main/java/dev/macdroid/s21/" + filename
        if (REPO / path).is_file():
            entries.append({"title":description,"path":path,"line":1,"text":description,
                "url":"https://github.com/tarekwasfy01/MacDroid---Xcode-27-Runner-on-Android/blob/main/"+path})
    return entries

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--tools",type=Path,help="Directory containing official scrcpy v5.2 release assets")
    parser.add_argument("--output",type=Path,required=True)
    parser.add_argument("--index-only",action="store_true")
    args = parser.parse_args()
    entries = index()
    if args.index_only:
        (PLUGIN/"knowledge/index.json").write_text(json.dumps(entries,ensure_ascii=False,indent=2)+"\n")
        return
    with tempfile.TemporaryDirectory() as tmp:
        stage = Path(tmp)/"macdroid-control"; stage.mkdir()
        for name in ("plugin.json","README.md","LICENSE","assets","skills","runtime","knowledge","tests","tooling"):
            src = PLUGIN/name
            if src.is_dir(): shutil.copytree(src,stage/name,ignore=shutil.ignore_patterns("__pycache__",".DS_Store","*.pyc"))
            elif src.exists(): shutil.copy2(src,stage/name)
        shutil.copy2(PLUGIN/"tooling/local-mcp.example.json",stage/"mcp.json")
        (stage/"knowledge/index.json").write_text(json.dumps(entries,ensure_ascii=False,indent=2)+"\n")
        for group in ("tools/cli","tools/remote-desktop","tools/guest-probes","upstream/mirrorcord","docs/development",
                      "docs/architecture","examples/workflows","fixtures/xcode","THIRD_PARTY_LICENSES"):
            for src in tracked(group):
                if not src.is_file() or src.is_symlink(): continue
                dest = stage/"payload"/src.relative_to(REPO)
                dest.parent.mkdir(parents=True,exist_ok=True); shutil.copy2(src,dest)
        for name in ("LICENSE","AGENTS.md"):
            shutil.copy2(REPO/name,stage/"payload"/name)
        if args.tools:
            dest = stage/"tool-bundles"; dest.mkdir()
            for name in ASSETS:
                src = args.tools/name
                if hashlib.sha256(src.read_bytes()).hexdigest() != PINNED[name]:
                    raise SystemExit("Checksum mismatch: "+name)
                shutil.copy2(src,dest/name)
            (dest/"SHA256SUMS.txt").write_text("".join(h+"  "+n+"\n" for n,h in PINNED.items()))
            (dest/"SOURCE.md").write_text("Official scrcpy v5.2 release assets: "+SOURCE_URL+
                "\nSource and license: https://github.com/Genymobile/scrcpy/tree/v5.2\n"
                "Archives retain upstream notices. ADB is supplied inside upstream scrcpy bundles; "
                "Google Android SDK terms may apply: https://developer.android.com/studio/terms\n")
        args.output.parent.mkdir(parents=True,exist_ok=True)
        with zipfile.ZipFile(args.output,"w",zipfile.ZIP_DEFLATED,compresslevel=5) as z:
            for p in sorted(stage.rglob("*")):
                if p.is_file(): z.write(p,p.relative_to(stage.parent))
        print(args.output)

if __name__ == "__main__": main()
