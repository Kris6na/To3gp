#!/usr/bin/env bash
# Downloads Plus Jakarta Sans (OFL-1.1) and JetBrains Mono (OFL-1.1) static TTFs
# into app/src/main/res/font/ for offline bundling in the APK.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
OUT="$ROOT/app/src/main/res/font"
mkdir -p "$OUT"

fetch_ttf() {
  local dest="$1"
  local primary="$2"
  local fallback="$3"

  if [ -s "$dest" ] && [ "$(wc -c < "$dest")" -gt 10000 ]; then
    return 0
  fi

  echo "Downloading $(basename "$dest")..."
  if ! curl -fL --retry 3 --retry-delay 2 "$primary" -o "$dest.tmp"; then
    echo "Primary URL failed, trying fallback..."
    curl -fL --retry 3 --retry-delay 2 "$fallback" -o "$dest.tmp"
  fi

  local size
  size="$(wc -c < "$dest.tmp")"
  if [ "$size" -lt 10000 ]; then
    echo "Downloaded file too small ($size bytes): $dest" >&2
    rm -f "$dest.tmp"
    exit 1
  fi
  mv "$dest.tmp" "$dest"
}

PJS_PRIMARY="https://raw.githubusercontent.com/tokotype/PlusJakartaSans/master/fonts/ttf"
PJS_FALLBACK="https://raw.githubusercontent.com/google/fonts/main/ofl/plusjakartasans/static"

JBM_PRIMARY="https://raw.githubusercontent.com/JetBrains/JetBrainsMono/master/fonts/ttf"
JBM_FALLBACK="https://raw.githubusercontent.com/google/fonts/main/ofl/jetbrainsmono/static"

fetch_ttf "$OUT/plus_jakarta_sans_regular.ttf" "$PJS_PRIMARY/PlusJakartaSans-Regular.ttf" "$PJS_FALLBACK/PlusJakartaSans-Regular.ttf"
fetch_ttf "$OUT/plus_jakarta_sans_medium.ttf"  "$PJS_PRIMARY/PlusJakartaSans-Medium.ttf"  "$PJS_FALLBACK/PlusJakartaSans-Medium.ttf"
fetch_ttf "$OUT/plus_jakarta_sans_bold.ttf"    "$PJS_PRIMARY/PlusJakartaSans-Bold.ttf"    "$PJS_FALLBACK/PlusJakartaSans-Bold.ttf"

fetch_ttf "$OUT/jetbrains_mono_regular.ttf"    "$JBM_PRIMARY/JetBrainsMono-Regular.ttf"   "$JBM_FALLBACK/JetBrainsMono-Regular.ttf"
fetch_ttf "$OUT/jetbrains_mono_medium.ttf"     "$JBM_PRIMARY/JetBrainsMono-Medium.ttf"    "$JBM_FALLBACK/JetBrainsMono-Medium.ttf"

ls -lh "$OUT"/*.ttf
