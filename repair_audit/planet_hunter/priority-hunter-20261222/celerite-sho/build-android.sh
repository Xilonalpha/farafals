#!/usr/bin/env bash
# Optional recipe; requires NDK r27c and verified official celerite2 source.
# Not executed on host. No promotion or app install.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")" && pwd)"
SRC="${CELERITE2_SOURCE_DIR:?verified unpacked celerite2-0.3.2 source}"
OUT="${OUTPUT_DIR:?separate output dir}"
CXX="${ANDROID_NDK_HOME:?Android NDK r27c}/toolchains/llvm/prebuilt/linux-x86_64/bin/clang++"
for pair in arm64-v8a:aarch64-linux-android30 armeabi-v7a:armv7a-linux-androideabi30 x86:i686-linux-android30 x86_64:x86_64-linux-android30; do
 abi="${pair%%:*}"; target="${pair#*:}"; mkdir -p "$OUT/$abi"
 "$CXX" --target="$target" -std=c++17 -DEIGEN_MPL2_ONLY -O2 -ffp-contract=off -fPIC -fvisibility=hidden -shared \
 -I"$SRC/c++/include" -I"$SRC/c++/vendor/eigen" "$ROOT/bridge.cpp" -static-libstdc++ \
 -Wl,-z,max-page-size=16384 -Wl,-z,defs -Wl,-soname,libcelerite_sho.so -Wl,--build-id=sha1 -o "$OUT/$abi/libcelerite_sho.so"
done
