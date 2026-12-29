#!/bin/bash
set -euo pipefail
javajars=${JVM_JARS:-/tmp/sint-leo-jars}
CP=$(printf '%s:' "$javajars"/*.jar)
python freeze.py > tls-for-kotlin.tsv.tmp
mv tls-for-kotlin.tsv.tmp tls-for-kotlin.tsv
sha256sum A/*.tsv bounds.tsv tls-for-kotlin.tsv > frozen-exact.sha256
sha256sum -c frozen-exact.sha256
java -Xmx512m -cp "study-exact.jar:$CP" com.synthesis.engine.xilon.ValidateKt B > tls-heldout.tsv 2>heldout.err
test ! -s heldout.err
test "$(wc -l <tls-heldout.tsv)" -eq "$(wc -l <bounds.tsv)"
