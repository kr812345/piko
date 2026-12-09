"""Speech to text. transcribe(path) -> str."""

from pathlib import Path

from faster_whisper import WhisperModel

from piko import config

_model = None


def transcribe(wav_path: Path) -> str:
    segments, _info = _load().transcribe(str(wav_path), language="en", vad_filter=True)
    return " ".join(segment.text.strip() for segment in segments).strip()


def preload() -> None:
    _load()


def _load():
    global _model
    if _model is None:
        _model = WhisperModel(
            config.WHISPER_MODEL,
            device=config.WHISPER_DEVICE,
            compute_type=config.WHISPER_COMPUTE,
        )
    return _model
