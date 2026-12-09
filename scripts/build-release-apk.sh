#!/usr/bin/env bash
# Build piko.apk for GitHub Releases (signed release if keystore present).
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
OUT="${1:-$ROOT/dist-apk/piko.apk}"
"$ROOT/scripts/fetch-llama-cpp.sh"
cd "$ROOT/android"

if [[ -f signing/keystore.properties ]]; then
  echo "Building signed release APK…"
  ./gradlew :app:assembleRelease --no-daemon
  SRC="$(find app/build/outputs/apk/release -name '*.apk' ! -name '*-unsigned.apk' | head -n1)"
else
  echo "No android/signing/keystore.properties — building debug APK."
  echo "Play / public distribution should use a signed release (see android/signing/README.md)."
  ./gradlew :app:assembleDebug --no-daemon
  SRC="$(find app/build/outputs/apk/debug -name '*.apk' | head -n1)"
fi

if [[ -z "${SRC:-}" || ! -f "$SRC" ]]; then
  echo "APK not found" >&2
  exit 1
fi

mkdir -p "$(dirname "$OUT")"
cp "$SRC" "$OUT"
echo "Wrote $OUT ($(du -h "$OUT" | cut -f1))"
echo "Upload: gh release create vX.Y.Z \"$OUT\" --generate-notes"
