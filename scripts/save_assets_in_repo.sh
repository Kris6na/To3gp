#!/usr/bin/env bash
# One-time script to bundle compiled ffmpeg (libffmpeg.so) and font files
# directly into the repository so CI never needs to download them.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
JNILIB_DIR="$ROOT/app/src/main/jniLibs/arm64-v8a"
FONT_DIR="$ROOT/app/src/main/res/font"

mkdir -p "$JNILIB_DIR" "$FONT_DIR"

echo "=== 1. Checking / Building FFmpeg ==="
SO_PATH="$JNILIB_DIR/libffmpeg.so"
if [ -s "$SO_PATH" ] && [ "$(wc -c < "$SO_PATH")" -gt 1000000 ]; then
  echo "Found existing libffmpeg.so ($(du -h "$SO_PATH" | cut -f1))."
else
  echo "libffmpeg.so not found or too small. Running build_ffmpeg.sh..."
  bash "$ROOT/scripts/build_ffmpeg.sh"
  if [ -s "$WORK/ffmpeg-src/ffmpeg" ] || [ -s "$ROOT/app/src/main/jniLibs/arm64-v8a/libffmpeg.so" ]; then
    echo "FFmpeg compiled and saved successfully."
  else
    echo "Error: FFmpeg compilation failed or libffmpeg.so was not produced." >&2
    exit 1
  fi
fi

echo "=== 2. Fetching & Bundling Fonts ==="
bash "$ROOT/scripts/fetch_fonts.sh"

echo "=== 3. Verification ==="
echo "jniLibs/arm64-v8a contents:"
ls -lh "$JNILIB_DIR"
echo "res/font contents:"
ls -lh "$FONT_DIR"

echo "All required binary assets and fonts are now saved in the repository!"
