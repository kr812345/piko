"""Local brain. One reply, either text or a single tool call."""

import json
import urllib.request
from dataclasses import dataclass

from piko import config


@dataclass
class Reply:
    text: str = ""
    tool: str = ""
    args: dict | None = None
    call: dict | None = None


def reply(messages: list[dict], tools: list[dict]) -> Reply:
    payload = {
        "model": config.OLLAMA_MODEL,
        "messages": messages,
        "tools": tools,
        "stream": False,
        "think": False,
        "keep_alive": config.OLLAMA_KEEP_ALIVE,
    }
    raw = _post("/api/chat", payload)
    message = raw.get("message", {})
    text = _visible(message.get("content") or "")
    calls = message.get("tool_calls") or []
    if not calls:
        return Reply(text=text)
    call = calls[0]
    function = call.get("function", {})
    args = function.get("arguments") or {}
    if isinstance(args, str):
        args = json.loads(args) if args else {}
    return Reply(text=text, tool=function.get("name", ""), args=args, call=call)


def _visible(text: str) -> str:
    if "</think>" in text:
        text = text.split("</think>", 1)[1]
    return text.strip()


def _post(path: str, payload: dict) -> dict:
    body = json.dumps(payload).encode()
    request = urllib.request.Request(
        config.OLLAMA_URL + path,
        data=body,
        headers={"Content-Type": "application/json"},
    )
    with urllib.request.urlopen(request, timeout=600) as response:
        return json.loads(response.read().decode())
