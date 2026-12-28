# Copyright (c) 2026 Tarek Wasfy
# SPDX-License-Identifier: GPL-3.0-or-later
import importlib.util
import json
import os
from pathlib import Path
import subprocess
import sys
import tarfile
import tempfile
import unittest
import zipfile

ROOT = Path(__file__).resolve().parents[1]
def module(name, path):
    spec = importlib.util.spec_from_file_location(name,path)
    mod = importlib.util.module_from_spec(spec); spec.loader.exec_module(mod)
    return mod

class ToolkitTests(unittest.TestCase):
    def rpc(self, requests, env=None):
        data = "".join(json.dumps(r)+"\n" for r in requests)
        p = subprocess.run([sys.executable,str(ROOT/"runtime/launch.py"),"mcp"],
                           input=data,text=True,capture_output=True,env=env,timeout=30,check=True)
        return [json.loads(l) for l in p.stdout.splitlines()]

    def test_protocol_and_search(self):
        results = self.rpc([
            {"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2024-11-05"}},
            {"jsonrpc":"2.0","method":"notifications/initialized"},
            {"jsonrpc":"2.0","id":2,"method":"tools/list"},
            {"jsonrpc":"2.0","id":3,"method":"tools/call","params":{"name":"find_documentation","arguments":{"query":"Dumpling Dispatch"}}},
            {"jsonrpc":"2.0","id":4,"method":"tools/call","params":{"name":"download_build","arguments":{"job":"../bad","directory":"/tmp"}}}
        ])
        self.assertEqual(len(results),4)
        self.assertEqual(len(results[1]["result"]["tools"]),7)
        hits = json.loads(results[2]["result"]["content"][0]["text"])["results"]
        self.assertTrue(any("builds.md" in h["path"] for h in hits))
        self.assertTrue(results[3]["result"]["isError"])

    def test_build_chain_with_fake_cli(self):
        with tempfile.TemporaryDirectory() as tmp:
            d=Path(tmp); cli=d/"fake.py"; project=d/"Soup.xcodeproj"; project.mkdir()
            cli.write_text("""import sys, tarfile, io
from pathlib import Path
action=sys.argv[1]
remote='a'*32
if action=='upload': print(remote)
elif action=='build': print('BUILD SUCCEEDED')
elif action=='download':
    with tarfile.open(remote+'.tar.gz','w:gz') as t:
        b=b'product'; i=tarfile.TarInfo('App'); i.size=len(b); t.addfile(i,io.BytesIO(b))
""")
            env={**os.environ,"MACDROID_CLI":str(cli),"MACDROID_JOB_DIR":str(d/"jobs")}
            env.pop("MACDROID_SERVER",None); env.pop("MACDROID_SERIAL",None)
            def call(name,args):
                r=self.rpc([{"jsonrpc":"2.0","id":1,"method":"tools/call","params":{"name":name,"arguments":args}}],env)[0]["result"]
                self.assertFalse(r.get("isError"),r)
                return json.loads(r["content"][0]["text"])
            job=call("submit_build",{"project":str(project),"scheme":"Soup"})["job"]
            import time
            for _ in range(50):
                status=call("get_build_status",{"job":job})
                if "finished" in status: break
                time.sleep(.05)
            self.assertEqual(status["exit_code"],0)
            self.assertIn("cleanup_reminder",status)
            artifact=call("download_build",{"job":job,"directory":str(d/"out")})
            self.assertEqual(artifact["members"],["App"])
            self.assertTrue(Path(artifact["path"]).is_file())

    def test_archive_traversal_rejected(self):
        launch=module("launch",ROOT/"runtime/launch.py")
        with tempfile.TemporaryDirectory() as tmp:
            d=Path(tmp); archive=d/"bad.zip"
            with zipfile.ZipFile(archive,"w") as z: z.writestr("../escape","bad")
            with self.assertRaises(ValueError): launch.extract(archive,d/"out")

    def test_schema_and_manifest(self):
        for p in (ROOT/"knowledge/schemas").glob("*.json"):
            self.assertEqual(json.loads(p.read_text())["properties"]["version"]["const"],1)
        self.assertEqual(json.loads((ROOT/"plugin.json").read_text())["version"],"1.3.0")

if __name__ == "__main__": unittest.main()
