#!/usr/bin/env bash
# Cross-compiles ffmpeg (with AMR-NB encoder) for Android arm64 and drops it in
# app/src/main/jniLibs/arm64-v8a/libffmpeg.so
set -euo pipefail

FFMPEG_TAG="${FFMPEG_TAG:-n6.1.1}"
AMR_VERSION="0.1.6"
API=29

NDK="${ANDROID_NDK_LATEST_HOME:-${ANDROID_NDK_HOME:-${ANDROID_NDK_ROOT:-}}}"
[ -d "$NDK" ] || { echo "Android NDK not found"; exit 1; }

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
WORK="$ROOT/build"
PREFIX="$WORK/prefix"
TC="$NDK/toolchains/llvm/prebuilt/linux-x86_64"
TRIPLE=aarch64-linux-android

export CC="$TC/bin/${TRIPLE}${API}-clang"
export CXX="$TC/bin/${TRIPLE}${API}-clang++"
export AR="$TC/bin/llvm-ar"
export RANLIB="$TC/bin/llvm-ranlib"
export STRIP="$TC/bin/llvm-strip"
export NM="$TC/bin/llvm-nm"

mkdir -p "$WORK" "$PREFIX"
cd "$WORK"

# --- opencore-amr (AMR-NB encoder) ---
curl -fL --retry 3 "https://downloads.sourceforge.net/opencore-amr/opencore-amr-${AMR_VERSION}.tar.gz" -o amr.tgz
tar xzf amr.tgz
( cd "opencore-amr-${AMR_VERSION}" &&
  ./configure --host=$TRIPLE --prefix="$PREFIX" --disable-shared --enable-static \
      --with-pic --disable-examples &&
  make -j"$(nproc)" && make install )

# --- ffmpeg from GitHub ---
git clone --depth 1 --branch "$FFMPEG_TAG" https://github.com/FFmpeg/FFmpeg ffmpeg-src
cd ffmpeg-src
./configure \
  --prefix="$PREFIX/ffmpeg" \
  --enable-cross-compile --target-os=android --arch=aarch64 \
  --cc="$CC" --cxx="$CXX" --ar="$AR" --ranlib="$RANLIB" --strip="$STRIP" --nm="$NM" \
  --enable-version3 --enable-libopencore-amrnb \
  --disable-autodetect --disable-doc --disable-debug \
  --disable-ffplay --disable-ffprobe --enable-pic --enable-small \
  --extra-cflags="-I$PREFIX/include -fPIE" \
  --extra-ldflags="-L$PREFIX/lib -pie" \
  --extra-libs="-lc++_static -lc++abi -lm"
make -j"$(nproc)" ffmpeg

mkdir -p "$ROOT/app/src/main/jniLibs/arm64-v8a"
"$STRIP" -o "$ROOT/app/src/main/jniLibs/arm64-v8a/libffmpeg.so" ffmpeg
ls -l "$ROOT/app/src/main/jniLibs/arm64-v8a/libffmpeg.so"
