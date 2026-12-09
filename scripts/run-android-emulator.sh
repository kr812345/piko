#!/usr/bin/env bash
# Run Piko mobile on the local Android emulator (WSL-friendly).
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
export ANDROID_HOME="${ANDROID_HOME:-$HOME/Android/Sdk}"
export JAVA_HOME="${JAVA_HOME:-$HOME/.local/jdk/current}"
export NDK_HOME="${NDK_HOME:-$ANDROID_HOME/ndk/27.2.12479018}"
export PATH="$JAVA_HOME/bin:$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$PATH"

AVD="${AVD:-piko_test_avd}"
APK_DEBUG="$ROOT/mobile/src-tauri/gen/android/app/build/outputs/apk/universal/debug/app-universal-debug.apk"

if ! adb devices | grep -q 'emulator-.*device'; then
  echo "Starting emulator $AVD..."
  nohup emulator -avd "$AVD" -no-snapshot-load -gpu swiftshader_indirect -no-audio >/tmp/piko-emulator.log 2>&1 &
  adb wait-for-device
  until [[ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" == "1" ]]; do
    sleep 2
  done
fi

# Host Ollama via emulator localhost
adb reverse tcp:11434 tcp:11434

if [[ "${REBUILD:-0}" == "1" ]] || [[ ! -f "$APK_DEBUG" ]]; then
  echo "Building debug x86_64 APK..."
  (cd "$ROOT/mobile" && npx tauri android build --debug --apk --target x86_64 --ci)
fi

echo "Installing $APK_DEBUG"
adb install -r "$APK_DEBUG"
adb shell pm grant com.krishna.mobile android.permission.RECORD_AUDIO 2>/dev/null || true
adb shell am start -n com.krishna.mobile/.MainActivity
echo "Piko launched. Ensure Ollama is running with qwen2.5:1.5b (adb reverse :11434 is set)."
