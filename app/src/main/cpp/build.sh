#!/bin/sh
# Usage: NDK=/path/to/android-ndk sh app/src/main/cpp/build.sh
cd "$(dirname "$0")" || exit 1
BIN="$(ls -d "$NDK"/toolchains/llvm/prebuilt/*/bin | head -1)"
for abi in arm64-v8a:aarch64-linux-android24 armeabi-v7a:armv7a-linux-androideabi24 x86_64:x86_64-linux-android24; do
  mkdir -p "../jniLibs/${abi%%:*}"
  "$BIN/clang++" --target="${abi##*:}" -O3 -ffast-math -fPIC -shared -nostdlib++ \
    -fno-exceptions -fno-rtti -fvisibility=hidden -ffunction-sections -Wall -Werror \
    -Wl,--gc-sections,-s,-z,max-page-size=16384,-soname,libstudymath.so \
    study_math.cpp -lm -o "../jniLibs/${abi%%:*}/libstudymath.so" || exit 1
done
ls -l ../jniLibs/*/libstudymath.so
