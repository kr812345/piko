"""Preload STT, TTS, and keep the brain model resident."""

from __future__ import annotations

import json
import urllib.request

from piko import config, ear, mouth


def run() -> None:
    _pick_ollama_model()
    ear.preload()
    mouth.preload()
    _warm_ollama()


def _pick_ollama_model() -> None:
    """Prefer an instruct tag when it is already pulled."""
    preferred = list(config.OLLAMA_MODEL_CANDIDATES)
    if config.OLLAMA_MODEL not in preferred:
        preferred.insert(0, config.OLLAMA_MODEL)
    try:
        with urllib.request.urlopen(config.OLLAMA_URL + "/api/tags", timeout=5) as response:
            payload = json.loads(response.read().decode())
    except Exception:
        return
    names = {model.get("name") for model in payload.get("models", [])}
    for candidate in preferred:
        if candidate in names:
            config.OLLAMA_MODEL = candidate
            return


def _warm_ollama() -> None:
    body = json.dumps(
        {
            "model": config.OLLAMA_MODEL,
            "messages": [{"role": "user", "content": "hi"}],
            "stream": False,
            "think": False,
            "keep_alive": config.OLLAMA_KEEP_ALIVE,
            "options": {"num_predict": 1},
        }
    ).encode()
    request = urllib.request.Request(
        config.OLLAMA_URL + "/api/chat",
        data=body,
        headers={"Content-Type": "application/json"},
        method="POST",
    )
    try:
        with urllib.request.urlopen(request, timeout=600) as response:
            response.read()
    except Exception:
        return
