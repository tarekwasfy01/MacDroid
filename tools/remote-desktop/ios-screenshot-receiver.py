#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (c) 2026 Tarek Wasfy
"""Loopback-only ADB reverse receiver for iOS App Store screenshots."""
import datetime
import os
from pathlib import Path
import socketserver
import struct
import subprocess
import sys
import tempfile
import threading
import time

DESKTOP = Path.home() / "Desktop"
PORT = 18769


def read_exact(stream, count):
    data = stream.read(count)
    if len(data) != count:
        raise ValueError("Incomplete frame")
    return data


def save(data):
    if not data.startswith(b"\xff\xd8") or not data.endswith(b"\xff\xd9"):
        raise ValueError("Expected JPEG")
    folder = DESKTOP / "MacDroid App Store Screenshots"
    folder.mkdir(exist_ok=True)
    with tempfile.TemporaryDirectory() as tmp:
        source = Path(tmp) / "frame.jpg"
        source.write_bytes(data)
        dimensions = subprocess.check_output(
            ["/usr/bin/sips", "-g", "pixelWidth", "-g", "pixelHeight", str(source)], text=True)
        values = [int(line.split(":")[-1]) for line in dimensions.splitlines()
                  if "pixelWidth:" in line or "pixelHeight:" in line]
        if len(values) != 2 or min(values) < 100 or max(values) > 8192:
            raise ValueError("Invalid image dimensions")
        width, height = (2796, 1290) if values[0] > values[1] else (1290, 2796)
        name = "iOS-" + datetime.datetime.now().strftime("%Y%m%d-%H%M%S-%f") + ".jpg"
        target = folder / name
        subprocess.run(["/usr/bin/sips", "-s", "format", "jpeg", "-s", "formatOptions",
                        "95", "-z", str(height), str(width), str(source), "--out", str(target)],
                       check=True, stdout=subprocess.DEVNULL, stderr=subprocess.PIPE)
        return target


class Handler(socketserver.StreamRequestHandler):
    def handle(self):
        self.request.settimeout(15)
        try:
            length = struct.unpack(">I", read_exact(self.rfile, 4))[0]
            if not 4 <= length <= 16 * 1024 * 1024:
                raise ValueError("Invalid frame size")
            target = save(read_exact(self.rfile, length))
            self.wfile.write(("saved=" + str(target) + "\n").encode())
        except Exception as error:
            print("Screenshot failed:", error, file=sys.stderr, flush=True)
            self.wfile.write(b"error\n")


class Server(socketserver.ThreadingTCPServer):
    allow_reuse_address = True
    daemon_threads = True


if __name__ == "__main__":
    if len(sys.argv) > 1:
        adb = sys.argv[1]
        serial = sys.argv[2] if len(sys.argv) > 2 else ""
        def reconnect():
            command = [adb] + (["-s", serial] if serial else [])
            while True:
                try:
                    listing = subprocess.run(command + ["reverse", "--list"], capture_output=True, timeout=8)
                    if listing.returncode == 0 and b"tcp:18769 tcp:18769" not in listing.stdout:
                        subprocess.run(command + ["reverse", "tcp:18769", "tcp:18769"],
                                       capture_output=True, timeout=8)
                except (OSError, subprocess.TimeoutExpired):
                    pass
                time.sleep(10)
        threading.Thread(target=reconnect, daemon=True).start()
    with Server(("127.0.0.1", PORT), Handler) as server:
        print("MacDroid screenshot receiver listening on loopback", flush=True)
        server.serve_forever()
