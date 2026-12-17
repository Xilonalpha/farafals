#!/usr/bin/env bash
set -eu
cd "$(dirname "$0")/../.."
tmp=$(mktemp -d); trap 'rm -rf "$tmp"' EXIT
base=app/src/main/java/com/synthesis
for n in 73 74 75 76; do
  echo "LOT $n (current production source)"
  testdir=repair_audit/lot${n}_tests
  if [ "$n" = 76 ]; then
    kotlinc "$base/data/remote/dto/ExoplanetDtos.kt" "$testdir/SerializedName.kt" "$testdir/Regression.kt" -include-runtime -d "$tmp/test.jar"
  else
    kotlinc "$base/engine/physics/AstrophysicsConstants.kt" "$testdir/Regression.kt" -include-runtime -d "$tmp/test.jar"
  fi
  java -jar "$tmp/test.jar"
done
