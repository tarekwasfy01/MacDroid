#!/usr/bin/env python3
# Copyright (c) 2026 Tarek Wasfy
# SPDX-License-Identifier: GPL-3.0-or-later
"""Portable MCP facade for the MacDroid CLI. Protocol output goes to stdout only."""
import base64
import hashlib
import json
import os
from pathlib import Path
import subprocess
import sys
import tarfile
import time
import uuid

HERE = Path(__file__).resolve().parent
PLUGIN = HERE.parent
REPO = PLUGIN.parents[1]
STATE = Path(os.environ.get("MACDROID_JOB_DIR", str(Path.home() / ".macdroid" / "jobs")))
CLI = Path(os.environ.get("MACDROID_CLI", str(REPO / "tools/cli/macdroid")))
if not os.environ.get("MACDROID_CLI") and (PLUGIN / "payload/tools/cli/macdroid").exists():
    CLI = PLUGIN / "payload/tools/cli/macdroid"

def command(action, *args):
    cmd = [sys.executable, str(CLI)]
    for env, flag in (("MACDROID_SERIAL", "-s"), ("MACDROID_SERVER", "--server")):
        if os.environ.get(env) and not (env == "MACDROID_SERVER" and action.startswith("android-")):
            cmd.extend([flag, os.environ[env]])
    return cmd + [action, *map(str, args)]

def run(action, *args, timeout=330):
    p = subprocess.run(command(action, *args), capture_output=True, timeout=timeout)
    if p.returncode:
        raise RuntimeError(p.stderr.decode(errors="replace")[-4000:] or f"{action}: exit {p.returncode}")
    return p.stdout

def file_hash(path):
    digest = hashlib.sha256()
    with path.open("rb") as f:
        for chunk in iter(lambda:f.read(1024*1024), b""): digest.update(chunk)
    return digest.hexdigest()

def decode(b):
    return b.decode(errors="replace").strip()

def jobfile(job):
    if not isinstance(job, str) or len(job) != 32 or any(c not in "0123456789abcdef" for c in job):
        raise ValueError("Expected a 32-character lowercase job ID")
    return STATE / (job + ".json")

def metadata(job):
    return json.loads(jobfile(job).read_text())

def schema(props=None, required=()):
    return {"type":"object", "properties":props or {}, "required":list(required), "additionalProperties":False}

S = {"type":"string"}
TOOLS = {
 "check_connection": ("Check ADB/HTTPS and guest status independently.", schema()),
 "submit_build": ("Upload a project and start a local background build. Requires a specific project and scheme.",
   schema({"project":S,"root":S,"scheme":S,"sdk":{"type":"string","enum":["iphoneos","macosx"]},
           "configuration":S,"action":{"type":"string","enum":["build","archive"]}}, ("project","scheme"))),
 "get_build_status": ("Read the local job state and log tail.", schema({"job":S}, ("job",))),
 "download_build": ("Download and inspect a completed remote job archive to a local directory.",
   schema({"job":S,"directory":S}, ("job","directory"))),
 "capture_guest_screen": ("Capture iOS via MacDroid, Android via ADB, or open macOS window capture with its helper.",
   schema({"target":{"type":"string","enum":["ios","android","macos"]},"window_id":S}, ("target",))),
 "diagnose_guest": ("Read guest diagnostics and MCP status without restarting anything.", schema()),
 "find_documentation": ("Search bundled documentation and source index.", schema({"query":S}, ("query",))),
}

def validate(name, args):
    if name not in TOOLS or not isinstance(args, dict):
        raise ValueError("Unknown tool or invalid arguments")
    spec = TOOLS[name][1]
    if set(args) - set(spec["properties"]) or set(spec["required"]) - set(args):
        raise ValueError("Unexpected or missing arguments")
    for k,v in args.items():
        p = spec["properties"][k]
        if not isinstance(v,str) or not v or ("enum" in p and v not in p["enum"]):
            raise ValueError("Invalid " + k)

def call(name, a):
    validate(name,a)
    if name in ("check_connection","diagnose_guest"):
        from concurrent.futures import ThreadPoolExecutor
        actions = [("status",()),("guest-status",()),("server-status",()),
                   ("mcp-status",("macos",)),("ios-status",()),("ios-render-status",())]
        if name == "diagnose_guest":
            actions = [("guest-diagnostics",()),("mcp-status",("macos",)),
                       ("ios-status",()),("ios-render-status",())]
        def inspect(item):
            action, args = item
            try: return action, {"ok":True,"output":decode(run(action,*args,timeout=45))[-12000:]}
            except Exception as e: return action, {"ok":False,"error":str(e)}
        with ThreadPoolExecutor(max_workers=4) as pool:
            return dict(pool.map(inspect,actions))
    if name == "submit_build":
        project = Path(a["project"]).expanduser().resolve(strict=True)
        root = Path(a.get("root",str(project.parent))).expanduser().resolve(strict=True)
        if project.suffix not in (".xcodeproj",".xcworkspace") or root not in project.parents:
            raise ValueError("Project must be an .xcodeproj or .xcworkspace inside root")
        # Transfer first. The CLI prints the committed remote job ID.
        output = decode(run("upload",project,"--root",root,timeout=1800))
        import re
        ids = re.findall(r"\b[a-f0-9]{32}\b",output)
        if not ids: raise RuntimeError("Upload did not return a job ID; inspect CLI output locally")
        remote = ids[-1]
        job = uuid.uuid4().hex
        STATE.mkdir(parents=True,exist_ok=True)
        log = STATE / (job + ".log")
        action = a.get("action","build")
        args = [remote,"--scheme",a["scheme"],"--sdk",a.get("sdk","iphoneos"),
                "--configuration",a.get("configuration","Release")]
        jobfile(job).write_text(json.dumps({"remote_id":remote,"action":action,"configuration":a.get("configuration","Release"),"created":time.time()}))
        with log.open("ab") as f:
            p = subprocess.Popen([sys.executable,str(Path(__file__).resolve()),"--build-child",job,action,*args],
                                 stdout=f,stderr=subprocess.STDOUT,start_new_session=True)
        return {"job":job,"remote_id":remote,"pid":p.pid,"state":"submitted"}
    if name == "get_build_status":
        m = metadata(a["job"])
        log = STATE / (a["job"] + ".log")
        result = {**m,"state":("succeeded" if m.get("exit_code")==0 else "failed")
                  if "finished" in m else "running",
                  "log_tail":log.read_text(errors="replace")[-12000:] if log.exists() else ""}
        if result["state"] == "succeeded" and m.get("configuration","Release") == "Release":
            result["cleanup_reminder"] = "After the final release, verify retained artifacts and logs, then clean only the completed job and disposable per-project caches."
        try:
            result["remote_status"] = json.loads(run("status",m["remote_id"],timeout=20))
        except Exception as e:
            result["remote_status_error"] = str(e)
        return result
    if name == "download_build":
        m = metadata(a["job"])
        if m.get("exit_code") != 0: raise ValueError("Wait for a successful finished job before downloading")
        directory = Path(a["directory"]).expanduser().resolve()
        directory.mkdir(parents=True,exist_ok=True)
        # CLI downloads into its cwd and verifies gzip. Inspect without extracting.
        p = subprocess.run(command("download",m["remote_id"]),cwd=directory,capture_output=True,timeout=1800)
        if p.returncode: raise RuntimeError(decode(p.stderr)[-4000:])
        archive = directory / (m["remote_id"] + ".tar.gz")
        with tarfile.open(archive,"r:gz") as t:
            members = t.getnames()
        return {"path":str(archive),"members":members[:1000],"member_count":len(members),
                "sha256":file_hash(archive),
                "cleanup_reminder":"After the final release, verify this archive and retained evidence before cleaning the completed remote job and disposable caches."}
    if name == "capture_guest_screen":
        target = a["target"]
        if target == "macos":
            window = a.get("window_id", "")
            if not window.isdecimal() or not 0 < int(window) <= 4294967295:
                raise ValueError("Provide a visible macOS window_id; guest Screen Recording permission is required")
            remote = CLI.with_name("macdroid-remote")
            cmd = [sys.executable, str(remote)]
            if os.environ.get("MACDROID_SERIAL"): cmd += ["-s", os.environ["MACDROID_SERIAL"]]
            if os.environ.get("MACDROID_SERVER"): cmd += ["--server", os.environ["MACDROID_SERVER"]]
            p = subprocess.run(cmd + ["window-frame", window, "-"], capture_output=True, timeout=110)
            if p.returncode: raise RuntimeError(decode(p.stderr)[-4000:] or "macOS capture failed")
            data = p.stdout
        else:
            data = run("ios-screenshot" if target=="ios" else "android-screenshot")
        if data.startswith(b"\x89PNG"): mime = "image/png"
        elif data.startswith(b"\xff\xd8"): mime = "image/jpeg"
        else: raise RuntimeError("Capture did not return a recognized image")
        return {"_image":base64.b64encode(data).decode(),"mimeType":mime}
    if name == "find_documentation":
        words = a["query"].lower().split()
        index = json.loads((PLUGIN / "knowledge/index.json").read_text())
        for path in (PLUGIN / "knowledge/recipes").glob("*.md"):
            index.append({"title":path.stem,"path":"knowledge/recipes/"+path.name,"line":1,"text":path.read_text()})
        for item in json.loads((PLUGIN / "knowledge/forum-sources.json").read_text())["sources"]:
            index.append({"title":item["community"]+" "+item["topic"],"path":"knowledge/forum-sources.json",
                          "line":1,"text":json.dumps(item),"url":item["url"]})
        hits = []
        for entry in index:
            content = (entry["title"]+" "+entry["text"]).lower()
            score = sum(w in content for w in words)
            if score: hits.append((score,entry))
        return {"results":[e for _,e in sorted(hits,key=lambda x:-x[0])[:12]]}
    raise ValueError("Unknown tool")

def respond(req):
    method = req.get("method")
    if method and method.startswith("notifications/"): return None
    if method == "initialize":
        version = req.get("params",{}).get("protocolVersion","2024-11-05")
        result = {"protocolVersion":version if version in ("2024-11-05","2025-03-26","2025-06-18") else "2024-11-05",
                  "capabilities":{"tools":{}},"serverInfo":{"name":"macdroid-control","version":"1.3.0"}}
    elif method == "ping": result = {}
    elif method == "tools/list":
        result = {"tools":[{"name":n,"description":d,"inputSchema":s} for n,(d,s) in TOOLS.items()]}
    elif method == "tools/call":
        params = req.get("params",{})
        try:
            value = call(params.get("name"),params.get("arguments",{}))
            if isinstance(value,dict) and "_image" in value:
                result = {"content":[{"type":"image","data":value["_image"],"mimeType":value["mimeType"]}]}
            else: result = {"content":[{"type":"text","text":json.dumps(value,ensure_ascii=False)}]}
        except Exception as e:
            result = {"isError":True,"content":[{"type":"text","text":str(e)}]}
    else:
        return {"jsonrpc":"2.0","id":req.get("id"),"error":{"code":-32601,"message":"Method not found"}}
    return {"jsonrpc":"2.0","id":req.get("id"),"result":result}

if __name__ == "__main__":
    if len(sys.argv)>1 and sys.argv[1]=="--build-child":
        job, action, *args = sys.argv[2:]
        m = metadata(job)
        try:
            p = subprocess.run(command(action,*args))
            m["exit_code"] = p.returncode
        except Exception as e:
            m["exit_code"] = 1
            print(str(e),flush=True)
        m["finished"] = time.time()
        tmp = jobfile(job).with_suffix(".tmp")
        tmp.write_text(json.dumps(m)); tmp.replace(jobfile(job))
        sys.exit(m["exit_code"])
    for line in sys.stdin:
        try:
            req = json.loads(line)
            response = respond(req)
            if response is not None: print(json.dumps(response),flush=True)
        except Exception as e:
            print(json.dumps({"jsonrpc":"2.0","id":None,"error":{"code":-32700,"message":str(e)}}),flush=True)
