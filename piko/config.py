"""One place to point piko at different local engines."""

from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
DATA = ROOT / "data"
NOTES = DATA / "notes.md"
CONTACTS = DATA / "contacts.json"
WHATSAPP_PROFILE = DATA / "whatsapp_profile"

# Ear. base.en + int8 is the fast CPU default for short commands.
WHISPER_MODEL = "base.en"
WHISPER_DEVICE = "cpu"
WHISPER_COMPUTE = "int8"

# Brain. Local Ollama. No API key. Prefer instruct when available.
OLLAMA_URL = "http://127.0.0.1:11434"
OLLAMA_MODEL = "qwen3:4b"
OLLAMA_MODEL_CANDIDATES = ("qwen3:4b-instruct", "qwen3:4b")
OLLAMA_KEEP_ALIVE = -1

# Mouth. Piper voice installed on PATH, or a full path to the binary.
PIPER_BIN = "piper"
PIPER_VOICE = str(DATA / "en_US-lessac-medium.onnx")

SAMPLE_RATE = 16_000

# Localhost control plane for the Windows wake hotkey.
CONTROL_HOST = "127.0.0.1"
CONTROL_PORT = 18765
HOTKEY_LABEL = "Ctrl+Alt+Space"
