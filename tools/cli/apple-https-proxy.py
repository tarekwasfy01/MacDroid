#!/usr/bin/env python3
# Copyright (c) 2026 Tarek Wasfy
"""Loopback-only Apple HTTPS CONNECT relay. TLS remains end-to-end."""
import select
import socket
import socketserver

class Relay(socketserver.StreamRequestHandler):
    def handle(self):
        try:
            line=self.rfile.readline(4096).decode("ascii").strip().split()
            if len(line)!=3 or line[0]!="CONNECT": return
            host,port=line[1].rsplit(":",1)
            host=host.lower()
            if port!="443" or not host.endswith(".apple.com"): return
            for _ in range(64):
                header=self.rfile.readline(4096)
                if header in (b"\r\n",b"\n",b""): break
            with socket.create_connection((host,443),timeout=15) as remote:
                remote.settimeout(None)
                self.wfile.write(b"HTTP/1.1 200 Connection Established\r\n\r\n")
                self.wfile.flush()
                sockets=[self.connection,remote]
                while True:
                    ready,_,_=select.select(sockets,[],[],120)
                    if not ready: return
                    for src in ready:
                        data=src.recv(65536)
                        if not data: return
                        (remote if src is self.connection else self.connection).sendall(data)
        except (OSError,ValueError,UnicodeError):
            return

class Server(socketserver.ThreadingTCPServer):
    allow_reuse_address=True
    daemon_threads=True

if __name__=="__main__":
    with Server(("127.0.0.1",18766),Relay) as server:
        server.serve_forever()
