"""Tool registry. Add a tool by writing a function and a schema."""

import json
import re
from datetime import datetime

from piko import config, whatsapp


def schemas() -> list[dict]:
    return [
        {
            "type": "function",
            "function": {
                "name": "clock",
                "description": "Current local date and time.",
                "parameters": {"type": "object", "properties": {}},
            },
        },
        {
            "type": "function",
            "function": {
                "name": "note",
                "description": "Append one line to the local note file.",
                "parameters": {
                    "type": "object",
                    "properties": {"text": {"type": "string"}},
                    "required": ["text"],
                },
            },
        },
        {
            "type": "function",
            "function": {
                "name": "whatsapp",
                "description": (
                    "Send a WhatsApp message to a saved contact. "
                    "Use when the user asks to WhatsApp, text, or message someone. "
                    "name must match a contact in contacts.json."
                ),
                "parameters": {
                    "type": "object",
                    "properties": {
                        "name": {
                            "type": "string",
                            "description": "Contact name from contacts.json, for example mom",
                        },
                        "message": {
                            "type": "string",
                            "description": "Exact message body to send",
                        },
                    },
                    "required": ["name", "message"],
                },
            },
        },
    ]


def run(name: str, args: dict | None) -> str:
    args = args or {}
    if name == "clock":
        return datetime.now().strftime("%A %d %B %Y, %H:%M")
    if name == "note":
        text = args.get("text")
        if not isinstance(text, str) or not text.strip():
            return "note needs a text string"
        config.DATA.mkdir(parents=True, exist_ok=True)
        with config.NOTES.open("a", encoding="utf-8") as handle:
            handle.write(text.strip() + "\n")
        return "saved"
    if name == "whatsapp":
        return _whatsapp(args)
    return f"unknown tool: {name}"


def _whatsapp(args: dict) -> str:
    contact = args.get("name")
    message = args.get("message")
    if not isinstance(contact, str) or not contact.strip():
        return "whatsapp needs a contact name"
    if not isinstance(message, str) or not message.strip():
        return "whatsapp needs a message"
    phone = _lookup_phone(contact.strip())
    if phone is None:
        return f"no contact named {contact.strip()}"
    if phone.startswith("error:"):
        return phone.removeprefix("error:")

    result = whatsapp.send(phone, message.strip())
    if result == "sent":
        return f"sent WhatsApp to {contact.strip().lower()}"
    return result


def _lookup_phone(name: str) -> str | None:
    path = config.CONTACTS
    if not path.exists():
        return "error:contacts.json is missing"
    try:
        contacts = json.loads(path.read_text(encoding="utf-8"))
    except json.JSONDecodeError:
        return "error:contacts.json is invalid"
    if not isinstance(contacts, dict):
        return "error:contacts.json must be a name-to-phone map"

    key = name.lower()
    raw = None
    for stored, value in contacts.items():
        if isinstance(stored, str) and stored.lower() == key:
            raw = value
            break
    if raw is None:
        return None
    digits = re.sub(r"\D", "", str(raw))
    if not 8 <= len(digits) <= 15:
        return f"error:bad phone number for {key}"
    return digits
