#!/usr/bin/env bash
set -eu
cd "$(dirname "$0")"
cc="${ANDROID_NDK_HOME:?NDK r27c}/toolchains/llvm/prebuilt/linux-x86_64/bin/clang"
build() {
  mkdir -p "../../jniLibs/$1"
  "$cc" --target="$2" -O2 -ffp-contract=off -fvisibility=hidden -fPIC -shared -Wl,-z,max-page-size=16384 -Wl,-z,defs -Wl,-soname,libastropy_bls.so -Wl,--build-id=sha1 bridge.c -lm -o "../../jniLibs/$1/libastropy_bls.so"
}
build arm64-v8a aarch64-linux-android30
build armeabi-v7a armv7a-linux-androideabi30
build x86 i686-linux-android30
build x86_64 x86_64-linux-android30
