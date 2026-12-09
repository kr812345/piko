"""Microphone. Enter-to-talk, or record until the room is quiet."""

import sys
import threading
import wave
from pathlib import Path

import numpy as np

from piko import config

FRAME_MS = 100
SPEECH_RMS = 300
MAX_SECONDS = 30


class ListenState:
    """Send once quiet has lasted silence_ms. Speech resets the quiet timer."""

    def __init__(self, silence_ms: int):
        self.silence_ms = silence_ms
        self.quiet_ms = 0
        self.noise = None

    def push(self, rms: float) -> bool:
        floor = 0.0 if self.noise is None else self.noise
        if rms > max(SPEECH_RMS, floor * 3.5):
            self.quiet_ms = 0
            return False
        self.quiet_ms += FRAME_MS
        self.noise = rms if self.noise is None else self.noise * 0.9 + rms * 0.1
        return self.quiet_ms >= self.silence_ms


def record() -> Path:
    """Press Enter to start, Enter again to stop."""
    print("Press Enter to speak.")
    input()
    print("Listening. Press Enter to send.")
    chunks: list = []

    def callback(indata, _frames, _time, status):
        if status:
            print(status, file=sys.stderr)
        chunks.append(indata.copy())

    _listen(callback, lambda: input())
    return _write(chunks)


def record_until_silence(silence_seconds: float = 2.0, stop: threading.Event | None = None) -> Path:
    """Listen, and return once there has been no voice for silence_seconds."""
    state = ListenState(int(silence_seconds * 1000))
    chunks: list = []
    samples = 0
    done = threading.Event()

    def callback(indata, _frames, _time, status):
        nonlocal samples
        if status:
            print(status, file=sys.stderr)
        chunk = indata.copy()
        chunks.append(chunk)
        samples += len(chunk)
        rms = float(np.sqrt(np.mean(chunk.astype(np.float32) ** 2)))
        stopped = stop is not None and stop.is_set()
        if stopped or samples >= config.SAMPLE_RATE * MAX_SECONDS or state.push(rms):
            done.set()

    _listen(callback, done.wait)
    return _write(chunks)


def record_until_stop(stop: threading.Event) -> Path:
    """Listen until stop is set (hotkey / Talk toggle), or hit the max length."""
    chunks: list = []
    samples = 0
    done = threading.Event()

    def callback(indata, _frames, _time, status):
        nonlocal samples
        if status:
            print(status, file=sys.stderr)
        chunks.append(indata.copy())
        samples += len(indata)
        if stop.is_set() or samples >= config.SAMPLE_RATE * MAX_SECONDS:
            done.set()

    _listen(callback, done.wait)
    return _write(chunks)


def _listen(callback, wait) -> None:
    import sounddevice as sd

    block = int(config.SAMPLE_RATE * FRAME_MS / 1000)
    with sd.InputStream(
        samplerate=config.SAMPLE_RATE,
        channels=1,
        dtype="int16",
        blocksize=block,
        callback=callback,
    ):
        wait()


def _write(chunks: list) -> Path:
    config.DATA.mkdir(parents=True, exist_ok=True)
    path = config.DATA / "last.wav"
    audio = np.concatenate(chunks) if chunks else np.zeros((0, 1), dtype="int16")
    with wave.open(str(path), "wb") as handle:
        handle.setnchannels(1)
        handle.setsampwidth(2)
        handle.setframerate(config.SAMPLE_RATE)
        handle.writeframes(audio.tobytes())
    return path
