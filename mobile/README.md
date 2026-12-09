# Piko Mobile (Tauri v2 + Rust)

Mobile version of Piko designed for Android (ARM64) running locally within ~1.5 GB RAM.

## Design

Uses the shared editorial-minimal tokens from [`../shared/design-tokens/`](../shared/design-tokens/). `src/tokens.css` is a mirror of the shared CSS — update shared first, then copy.

## Architecture

- **UI**: Zero-framework vanilla HTML/CSS/JS (runs directly inside Android WebView).
- **Core**: Rust backend (`mobile/src-tauri/`):
  - [`hands.rs`](src-tauri/src/hands.rs): Action executor supporting `clock`, `note` (to-do list), `alarm`, `call_contact`, `send_sms`, `whatsapp`, and `play_music` (Spotify).
  - [`brain.rs`](src-tauri/src/brain.rs): High-efficiency async LLM client for Qwen2.5-1.5B (or Ollama/llama.cpp server).
  - [`loop_engine.rs`](src-tauri/src/loop_engine.rs): Ordered agent loop matching desktop Piko (`loop.py`).

## Building & Running

### Requirements for Android APK:
- Android SDK (`platforms/android-35`+) & NDK (located at `/home/krishna/Android/Sdk`)
- JDK 17 or 21 (`sudo apt install openjdk-17-jdk`)

### To initialize and build the Android APK:
```bash
cd mobile
npx tauri android init
npx tauri android build --apk
```

### Emulator (laptop) testing

Use the x86_64 emulator instead of a physical phone:

```bash
# one-time: portable JDK if system Java is missing
# (already at ~/.local/jdk/current if you used the earlier setup)

# Ollama must be running on the host with qwen2.5:1.5b
ollama serve   # if not already up

./scripts/run-android-emulator.sh
# REBUILD=1 ./scripts/run-android-emulator.sh   # force rebuild debug APK
```

On first launch, tap **Start with laptop brain** (skips the ~980 MB download). The script sets `adb reverse tcp:11434` so the app’s `127.0.0.1:11434` reaches host Ollama.
