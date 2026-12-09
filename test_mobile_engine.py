import json
import urllib.request
from datetime import datetime

SYSTEM_PROMPT = """You are piko, a voice AI assistant on mobile.
Always execute the relevant tool immediately when requested. Do not ask for confirmation.
Available tools:
- clock: Get current local time.
- note: Save a note or to-do.
- alarm: Set an alarm (hour, minute).
- call_contact: Call someone.
- send_sms: Send a text message.
- whatsapp: Send a WhatsApp message.
- play_music: Play music or Spotify."""

TOOLS = [
    {
        "type": "function",
        "function": {
            "name": "clock",
            "description": "Current local date and time.",
            "parameters": {"type": "object", "properties": {}}
        }
    },
    {
        "type": "function",
        "function": {
            "name": "note",
            "description": "Append one line to the local note file / to-do list.",
            "parameters": {
                "type": "object",
                "properties": {"text": {"type": "string"}},
                "required": ["text"]
            }
        }
    },
    {
        "type": "function",
        "function": {
            "name": "alarm",
            "description": "Set an alarm or timer.",
            "parameters": {
                "type": "object",
                "properties": {
                    "hour": {"type": "integer"},
                    "minute": {"type": "integer"},
                    "message": {"type": "string"}
                },
                "required": ["hour", "minute"]
            }
        }
    },
    {
        "type": "function",
        "function": {
            "name": "call_contact",
            "description": "Call a person by contact name or phone number.",
            "parameters": {
                "type": "object",
                "properties": {
                    "name_or_number": {"type": "string"}
                },
                "required": ["name_or_number"]
            }
        }
    },
    {
        "type": "function",
        "function": {
            "name": "send_sms",
            "description": "Send an SMS text message to a contact or phone number.",
            "parameters": {
                "type": "object",
                "properties": {
                    "recipient": {"type": "string"},
                    "message": {"type": "string"}
                },
                "required": ["recipient", "message"]
            }
        }
    },
    {
        "type": "function",
        "function": {
            "name": "whatsapp",
            "description": "Send a WhatsApp message to a contact or phone number.",
            "parameters": {
                "type": "object",
                "properties": {
                    "name_or_number": {"type": "string"},
                    "message": {"type": "string"}
                },
                "required": ["name_or_number", "message"]
            }
        }
    },
    {
        "type": "function",
        "function": {
            "name": "play_music",
            "description": "Play a track, artist, album, or playlist on Spotify.",
            "parameters": {
                "type": "object",
                "properties": {
                    "query": {"type": "string"}
                },
                "required": ["query"]
            }
        }
    }
]

def execute_mobile_tool(name, args):
    if name == "clock":
        return datetime.now().strftime("%A %d %B %Y, %H:%M")
    elif name == "note":
        return f"Saved note: '{args.get('text', '')}'"
    elif name == "alarm":
        return f"Alarm set for {args.get('hour', 0):02d}:{args.get('minute', 0):02d} ({args.get('message', 'Alarm')})"
    elif name == "call_contact":
        return f"Calling {args.get('name_or_number')}"
    elif name == "send_sms":
        return f"SMS sent to {args.get('recipient')}: '{args.get('message')}'"
    elif name == "whatsapp":
        return f"WhatsApp dispatched to {args.get('name_or_number')}: '{args.get('message')}'"
    elif name == "play_music":
        return f"Playing '{args.get('query')}' on Spotify"
    return f"Unknown tool: {name}"

def chat(messages):
    payload = {
        "model": "qwen2.5:1.5b",
        "messages": messages,
        "tools": TOOLS,
        "stream": False,
        "keep_alive": -1
    }
    req = urllib.request.Request(
        "http://127.0.0.1:11434/api/chat",
        data=json.dumps(payload).encode("utf-8"),
        headers={"Content-Type": "application/json"}
    )
    with urllib.request.urlopen(req, timeout=60) as res:
        return json.loads(res.read().decode("utf-8"))

def run_test(prompt):
    print(f"\n==================================================")
    print(f"User: \"{prompt}\"")
    messages = [
        {"role": "system", "content": SYSTEM_PROMPT},
        {"role": "user", "content": prompt}
    ]
    res = chat(messages)
    msg = res.get("message", {})
    content = (msg.get("content") or "").strip()
    calls = msg.get("tool_calls", [])

    if not calls:
        print(f"Piko: {content}")
        return

    first_call = calls[0]["function"]
    name = first_call["name"]
    args = first_call.get("arguments", {})
    if isinstance(args, str):
        args = json.loads(args)

    print(f"-> [TRIGGERED TOOL] {name} with args: {args}")
    tool_result = execute_mobile_tool(name, args)
    print(f"-> [DEVICE RESULT]  {tool_result}")

    messages.append({"role": "assistant", "content": content, "tool_calls": calls})
    messages.append({"role": "tool", "tool_name": name, "content": tool_result})

    res2 = chat(messages)
    reply2 = (res2.get("message", {}).get("content") or "").strip()
    print(f"Piko (Spoken Output): \"{reply2 or tool_result}\"")

if __name__ == "__main__":
    prompts = [
        "What time is it?",
        "Add milk and bread to my note list",
        "Set an alarm for 7:30 tomorrow morning",
        "Play Bohemian Rhapsody by Queen on Spotify",
        "Call Mom right now",
        "Send an SMS to Alice saying I will arrive soon",
        "Send a WhatsApp message to Alex saying let us meet at 6 PM"
    ]
    for p in prompts:
        run_test(p)
