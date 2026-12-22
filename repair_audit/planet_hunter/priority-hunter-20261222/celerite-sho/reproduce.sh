#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")" && pwd)"
export BUILD_DIR="${BUILD_DIR:-$(mktemp -d)}"
mkdir -p "$BUILD_DIR"; export BUILD_DIR="$(cd "$BUILD_DIR" && pwd)"
export FITS_DIR="${FITS_DIR:-$BUILD_DIR/fits}"
mkdir -p "$FITS_DIR"; export FITS_DIR="$(cd "$FITS_DIR" && pwd)"
python "$ROOT/fetch-release.py"
python "$ROOT/fetch-fits.py"
tar xf "$BUILD_DIR/celerite2-0.3.2.tar.gz" -C "$BUILD_DIR"
unzip -o -q "$BUILD_DIR"/celerite2-0.3.2-*.whl -d "$BUILD_DIR/py"
export PYTHONPATH="$BUILD_DIR/py:${PYTHONPATH:-}"
CX="${CXX:-g++}"; CXFLAGS=(-std=c++17 -DEIGEN_MPL2_ONLY -O2 -ffp-contract=off -fvisibility=hidden -fPIC -shared)
INC=(-I"$BUILD_DIR/celerite2-0.3.2/c++/include" -I"$BUILD_DIR/celerite2-0.3.2/c++/vendor/eigen")
"$CX" -DCELERITE_SHO_HOST "${CXFLAGS[@]}" "${INC[@]}" "$ROOT/bridge.cpp" -o "$BUILD_DIR/libcelerite_sho_host.so"
python "$ROOT/verify.py" | tee "$BUILD_DIR/comparison.tsv"
JH="${JNI_HEADERS:-${JAVA_HOME:-/usr/lib/jvm/java-21-openjdk-amd64}/include}"
if [[ ! -s "$JH/jni.h" ]]; then
 JH="$BUILD_DIR/jni-headers"; mkdir -p "$JH"
 curl -fsSL --retry 2 --max-time 40 https://raw.githubusercontent.com/openjdk/jdk/jdk-21%2B35/src/java.base/share/native/include/jni.h -o "$JH/jni.h"
 curl -fsSL --retry 2 --max-time 40 https://raw.githubusercontent.com/openjdk/jdk/jdk-21%2B35/src/java.base/unix/native/include/jni_md.h -o "$JH/jni_md.h"
 (cd "$JH" && printf '%s  %s\n' 99e64ebbe749e6df284f852f11b3c73f6ea97baf15120428f40f887fe0616e61 jni.h 88cb5c33e306900dd35a78d5a439087123b8e91b0986bb5acb42cc9bd2fcc42 jni_md.h | sha256sum -c -)
fi
"$CX" "${CXFLAGS[@]}" "${INC[@]}" -I"$JH" -I"$JH/linux" "$ROOT/bridge.cpp" -o "$BUILD_DIR/libcelerite_sho.so"
java -Djava.library.path="$BUILD_DIR" "$ROOT/CeleriteShoNative.java" > "$BUILD_DIR/jni-result.tsv"
python "$ROOT/verify-jni.py"
echo "Verified host outputs in $BUILD_DIR; no Android build/readiness implied."
