#!/usr/bin/env python3
# Copyright (c) 2026 Tarek Wasfy
from pathlib import Path
import sys

path = Path(sys.argv[1]) / "AsyncNetworkService/AsyncHTTPNetworkService.swift"
path.chmod(path.stat().st_mode | 0o200)
text = path.read_text()
old = "try await self.urlSession.data(for: modifiedRequest)"
assert text.count(old) == 1
path.write_text(text.replace(old, "try await MacDroidTransport.data(for: modifiedRequest, session: self.urlSession)"))
