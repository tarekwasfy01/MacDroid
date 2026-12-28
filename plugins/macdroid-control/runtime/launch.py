#!/usr/bin/env python3
# Copyright (c) 2026 Tarek Wasfy
# SPDX-License-Identifier: GPL-3.0-or-later
"""Launch MCP or CLI with verified, optional platform tools in a user cache."""
import hashlib
import os
from pathlib import Path, PurePosixPath
import platform
import shutil
import stat
import subprocess
import sys
import tarfile
import tempfile
import zipfile

ROOT = Path(__file__).resolve().parent.parent

def platform_asset():
    machine = platform.machine().lower()
    arch = {"arm64":"aarch64", "amd64":"x86_64"}.get(machine,machine)
    osname = platform.system().lower()
    return {("darwin","aarch64"):"scrcpy-macos-aarch64-v5.2.tar.gz",
            ("darwin","x86_64"):"scrcpy-macos-x86_64-v5.2.tar.gz",
            ("linux","x86_64"):"scrcpy-linux-x86_64-v5.2.tar.gz",
            ("windows","x86_64"):"scrcpy-win64-v5.2.zip",
            ("windows","aarch64"):"scrcpy-winarm64-v5.2.zip",
            ("windows","x86"):"scrcpy-win32-v5.2.zip"}.get((osname,arch))

def extract(archive, dest):
    def safe(name):
        p = PurePosixPath(name.replace("\\","/"))
        if p.is_absolute() or ".." in p.parts or any(":" in x for x in p.parts):
            raise ValueError("Unsafe archive entry")
        return dest.joinpath(*p.parts)
    if zipfile.is_zipfile(archive):
        with zipfile.ZipFile(archive) as z:
            for entry in z.infolist():
                path = safe(entry.filename)
                if stat.S_ISLNK(entry.external_attr >> 16): raise ValueError("Symlink not supported")
                if entry.is_dir(): path.mkdir(parents=True,exist_ok=True)
                else:
                    path.parent.mkdir(parents=True,exist_ok=True)
                    with z.open(entry) as src, path.open("wb") as out: shutil.copyfileobj(src,out)
    else:
        with tarfile.open(archive) as t:
            for entry in t:
                path = safe(entry.name)
                if entry.isdir(): path.mkdir(parents=True,exist_ok=True)
                elif entry.isfile():
                    path.parent.mkdir(parents=True,exist_ok=True)
                    with t.extractfile(entry) as src, path.open("wb") as out: shutil.copyfileobj(src,out)
                    path.chmod(entry.mode & 0o777)
                else: raise ValueError("Unsupported archive entry")

def tools_env():
    env = os.environ.copy()
    asset = platform_asset()
    archive = ROOT / "tool-bundles" / (asset or "unsupported")
    manifest = ROOT / "tool-bundles/SHA256SUMS.txt"
    if archive.is_file() and manifest.is_file():
        sums = dict(line.split(None,1)[::-1] for line in manifest.read_text().splitlines() if line.strip())
        expected = sums.get(asset,"").strip()
        digest = hashlib.sha256(archive.read_bytes()).hexdigest()
        if len(expected)!=64 or digest != expected: raise ValueError("Tool bundle checksum mismatch")
        cache = Path(env.get("MACDROID_TOOL_CACHE",str(Path.home()/".cache/macdroid-tools"))) / digest
        if not (cache/".complete").exists():
            cache.parent.mkdir(parents=True,exist_ok=True)
            with tempfile.TemporaryDirectory(dir=cache.parent) as tmp:
                stage = Path(tmp)/"unpacked"; stage.mkdir()
                extract(archive,stage)
                (stage/".complete").touch()
                try: stage.rename(cache)
                except OSError:
                    if not (cache/".complete").exists(): raise
        exe = "scrcpy.exe" if os.name=="nt" else "scrcpy"
        viewer = next(cache.rglob(exe),None)
        if viewer:
            env.setdefault("MACDROID_SCRCPY",str(viewer))
            env["PATH"] = str(viewer.parent)+os.pathsep+env.get("PATH","")
            adb = viewer.parent / ("adb.exe" if os.name=="nt" else "adb")
            if adb.is_file(): env.setdefault("ADB",str(adb))
    return env

if __name__ == "__main__":
    try:
        env = tools_env()
        mode = sys.argv[1] if len(sys.argv)>1 else "mcp"
        if mode == "mcp": cmd = [sys.executable,str(ROOT/"runtime/macdroid_tools.py"),*sys.argv[2:]]
        elif mode in ("cli","guest-mcp"):
            cli = ROOT/"payload/tools/cli/macdroid"
            if not cli.exists(): cli = ROOT.parents[1]/"tools/cli/macdroid"
            if mode == "guest-mcp":
                cmd = [sys.executable,str(cli.with_name("macdroid-mcp"))]
                for key,flag in (("MACDROID_SERIAL","--serial"),("MACDROID_SERVER","--server")):
                    if env.get(key): cmd.extend([flag,env[key]])
                cmd.extend(sys.argv[2:])
            else:
                cmd = [sys.executable,str(cli),*sys.argv[2:]]
        else: raise ValueError("Use mcp, cli or guest-mcp")
        sys.exit(subprocess.call(cmd,env=env))
    except (OSError,ValueError) as e:
        print(str(e),file=sys.stderr); sys.exit(1)
