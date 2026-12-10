#!/usr/bin/env python3
"""Serve the marketing site (and APK under site/downloads/) on port 8080."""

from __future__ import annotations

import http.server
import mimetypes
import socketserver
from pathlib import Path

PORT = 8080
ROOT = Path(__file__).resolve().parents[1] / "site"

# Android Chrome finalizes APKs more reliably with the package MIME type.
mimetypes.add_type("application/vnd.android.package-archive", ".apk")


class Handler(http.server.SimpleHTTPRequestHandler):
    def __init__(self, *args, **kwargs):
        super().__init__(*args, directory=str(ROOT), **kwargs)

    def end_headers(self) -> None:
        if self.path.split("?", 1)[0].endswith(".apk"):
            self.send_header(
                "Content-Disposition",
                'attachment; filename="piko.apk"',
            )
            self.send_header("Cache-Control", "no-store")
        super().end_headers()


if __name__ == "__main__":
    with socketserver.TCPServer(("0.0.0.0", PORT), Handler) as httpd:
        print(f"Serving {ROOT} at http://0.0.0.0:{PORT}")
        httpd.serve_forever()
