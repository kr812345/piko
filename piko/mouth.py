"""Text to speech. speak(text) plays audio, or writes a wav if there is no speaker."""

import wave
from pathlib import Path

from piper import PiperVoice

from piko import config

_voice = None


def speak(text: str) -> Path | None:
    if not text.strip():
        return None
    path = _synthesize(text, config.DATA / "last_reply.wav")
    if not _play(path):
        print(text)
    return path


def synthesize_to(text: str, path: Path) -> Path:
    return _synthesize(text, path)


def preload() -> None:
    _load()


def _synthesize(text: str, path: Path) -> Path:
    config.DATA.mkdir(parents=True, exist_ok=True)
    with wave.open(str(path), "wb") as handle:
        _load().synthesize_wav(text, handle)
    return path


def _load() -> PiperVoice:
    global _voice
    if _voice is None:
        _voice = PiperVoice.load(config.PIPER_VOICE)
    return _voice


def _play(path: Path) -> bool:
    try:
        import numpy as np
        import sounddevice as sd
    except Exception:
        return False
    with wave.open(str(path), "rb") as handle:
        audio = np.frombuffer(handle.readframes(handle.getnframes()), dtype=np.int16)
        rate = handle.getframerate()
    try:
        sd.play(audio, rate)
        sd.wait()
    except Exception:
        return False
    return True
