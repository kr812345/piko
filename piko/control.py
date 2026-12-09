"""Localhost control plane for the Windows wake hotkey."""

from __future__ import annotations

import json
import threading
import urllib.error
import urllib.request
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from typing import Callable

from piko import config

ToggleFn = Callable[[], None]


def ready() -> bool:
    try:
        with urllib.request.urlopen(_url("/ready"), timeout=1.0) as response:
            return response.status == 200
    except (urllib.error.URLError, TimeoutError, OSError):
        return False


def request_toggle() -> bool:
    try:
        request = urllib.request.Request(_url("/toggle-listen"), method="POST", data=b"")
        with urllib.request.urlopen(request, timeout=2.0) as response:
            return response.status == 200
    except (urllib.error.URLError, TimeoutError, OSError):
        return False


def start(on_toggle: ToggleFn, ready_flag: threading.Event) -> ThreadingHTTPServer:
    server = ThreadingHTTPServer(
        (config.CONTROL_HOST, config.CONTROL_PORT),
        _handler(on_toggle, ready_flag),
    )
    thread = threading.Thread(target=server.serve_forever, daemon=True)
    thread.start()
    return server


def _url(path: str) -> str:
    return f"http://{config.CONTROL_HOST}:{config.CONTROL_PORT}{path}"


def _handler(on_toggle: ToggleFn, ready_flag: threading.Event):
    class Handler(BaseHTTPRequestHandler):
        def log_message(self, format: str, *args) -> None:
            return

        def do_GET(self) -> None:
            if self.path.rstrip("/") == "/ready":
                if ready_flag.is_set():
                    self._json(200, {"ok": True})
                else:
                    self._json(503, {"ok": False, "reason": "warming"})
                return
            self._json(404, {"error": "not found"})

        def do_POST(self) -> None:
            path = self.path.rstrip("/")
            length = int(self.headers.get("Content-Length", "0") or "0")
            if length:
                self.rfile.read(length)
            if path == "/toggle-listen":
                if not ready_flag.is_set():
                    self._json(503, {"ok": False, "reason": "warming"})
                    return
                try:
                    on_toggle()
                except Exception as exc:
                    self._json(500, {"ok": False, "error": str(exc)})
                    return
                self._json(200, {"ok": True})
                return
            if path == "/shutdown":
                self._json(200, {"ok": True})
                threading.Thread(target=self.server.shutdown, daemon=True).start()
                return
            self._json(404, {"error": "not found"})

        def _json(self, status: int, payload: dict) -> None:
            body = json.dumps(payload).encode()
            self.send_response(status)
            self.send_header("Content-Type", "application/json")
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)

    return Handler
