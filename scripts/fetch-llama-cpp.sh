#!/usr/bin/env bash
# Clone/checkout the pinned llama.cpp revision into android/third_party/llama.cpp
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
DIR="$ROOT/android/third_party/llama.cpp"
REV_FILE="$ROOT/android/third_party/llama.cpp.rev"
REV="$(tr -d '[:space:]' < "$REV_FILE")"
URL="${LLAMA_CPP_URL:-https://github.com/ggml-org/llama.cpp.git}"

if [[ -f "$DIR/CMakeLists.txt" ]]; then
  if [[ -d "$DIR/.git" ]]; then
    CURRENT="$(git -C "$DIR" rev-parse HEAD 2>/dev/null || true)"
    if [[ "$CURRENT" == "$REV" ]]; then
      echo "llama.cpp already at $REV"
      exit 0
    fi
    echo "Updating llama.cpp $CURRENT → $REV"
    git -C "$DIR" fetch --depth 1 origin "$REV"
    git -C "$DIR" checkout --force "$REV"
    exit 0
  fi
fi

echo "Fetching llama.cpp @$REV into $DIR"
rm -rf "$DIR"
mkdir -p "$DIR"
git clone --filter=blob:none --no-checkout "$URL" "$DIR"
git -C "$DIR" fetch --depth 1 origin "$REV"
git -C "$DIR" checkout --force "$REV"
echo "Ready: $(git -C "$DIR" rev-parse HEAD)"
