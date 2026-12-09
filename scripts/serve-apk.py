#!/usr/bin/env python3
"""Serve the marketing site (and APK under site/downloads/) on port 8080."""

from __future__ import annotations

import http.server
import socketserver
from pathlib import Path

PORT = 8080
ROOT = Path(__file__).resolve().parents[1] / "site"


class Handler(http.server.SimpleHTTPRequestHandler):
    def __init__(self, *args, **kwargs):
        super().__init__(*args, directory=str(ROOT), **kwargs)


if __name__ == "__main__":
    with socketserver.TCPServer(("0.0.0.0", PORT), Handler) as httpd:
        print(f"Serving {ROOT} at http://0.0.0.0:{PORT}")
        httpd.serve_forever()
