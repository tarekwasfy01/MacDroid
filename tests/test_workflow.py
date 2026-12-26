# Copyright (c) 2026 Tarek Wasfy
# SPDX-License-Identifier: GPL-3.0-or-later
import importlib.machinery
import importlib.util
import json
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch

loader = importlib.machinery.SourceFileLoader(
    "workflow", str(Path(__file__).resolve().parents[1] / "tools/cli/macdroid-workflow"))
spec = importlib.util.spec_from_loader(loader.name, loader)
workflow = importlib.util.module_from_spec(spec)
loader.exec_module(workflow)


class WorkflowTests(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.file = Path(self.tmp.name) / "workflow.json"
        self.value = {
            "version": 1, "source": {"mode": "mounted-smb",
                "shareMount": "/Volumes/Share", "guestProject": "/Volumes/Share/App.xcodeproj"},
            "resultRoot": "/Volumes/Share/Results", "scheme": "App"}

    def load(self):
        self.file.write_text(json.dumps(self.value))
        return workflow.load_workflow(self.file)

    def test_smb_export_requires_explicit_signing_and_options(self):
        self.value.update(action="archive", export=True)
        with self.assertRaises(SystemExit):
            self.load()
        self.value.update(allowSigning=True, exportOptions="/Volumes/Share/ExportOptions.plist")
        self.assertTrue(self.load()["export"])
        self.value["exportOptions"] = "/Volumes/Share/../Other.plist"
        with self.assertRaises(SystemExit):
            self.load()

    def test_upload_build_failure_saves_log_without_download(self):
        project = Path(self.tmp.name) / "App.xcodeproj"
        project.mkdir()
        value = {"source": {"mode": "upload", "root": self.tmp.name, "project": str(project)},
                 "scheme": "App", "artifactDirectory": self.tmp.name}
        class Reply:
            returncode = 0
            stdout = "a" * 32 + "\n"
            stderr = ""
        calls = []
        def fake_call(args, action, *items, **kwargs):
            calls.append(action)
            return Reply() if action == "upload" else 134
        with patch.object(workflow, "call", fake_call), patch.object(workflow, "save_job_log", return_value=0) as log:
            self.assertEqual(workflow.upload_workflow(None, value), 134)
        self.assertEqual(calls, ["upload", "build"])
        log.assert_called_once()

    def test_archive_export_then_download(self):
        project = Path(self.tmp.name) / "App.xcodeproj"
        project.mkdir()
        value = {"source": {"mode": "upload", "root": self.tmp.name, "project": str(project)},
                 "scheme": "App", "action": "archive", "export": True,
                 "artifactDirectory": self.tmp.name}
        class Reply:
            returncode = 0
            stdout = "b" * 32 + "\n"
            stderr = ""
        calls = []
        def fake_call(args, action, *items, **kwargs):
            calls.append(action)
            return Reply() if action == "upload" else 0
        with patch.object(workflow, "call", fake_call), patch.object(workflow, "save_job_log", return_value=0):
            self.assertEqual(workflow.upload_workflow(None, value), 0)
        self.assertEqual(calls, ["upload", "archive", "export", "download"])


if __name__ == "__main__":
    unittest.main()
