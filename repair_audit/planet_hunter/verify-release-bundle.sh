#!/usr/bin/env bash
# Read-only bundle verification. No signing material or uploads.
set -euo pipefail
evidence="${BUNDLE_EVIDENCE_DIRECTORY:-hunter-release-evidence}"
mkdir -p -- "$evidence"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
curl -fsSL --retry 3 'https://github.com/google/bundletool/releases/download/1.18.2/bundletool-all-1.18.2.jar' -o "$tmp/bundletool.jar"
echo "378b5434cd1378bef6b2bc527b8c7f0ff2584b273830335bce54d6d0813c8584  $tmp/bundletool.jar" | sha256sum -c
shopt -s nullglob
if [[ $# == 1 ]]; then
    bundle="$1"
    [[ -f "$bundle" && "$bundle" == *.aab ]]
elif [[ $# == 0 ]]; then
    bundles=(app/build/outputs/bundle/release/*.aab)
    test "${#bundles[@]}" -eq 1
    bundle="${bundles[0]}"
else
    echo 'Usage: verify-release-bundle.sh [FILE.aab]' >&2
    exit 2
fi
if [[ -n "${BUNDLE_EXPECTED_UPLOAD_CERT_SHA256:-}" ]]; then
    java repair_audit/final_release/VerifyUploadCertificate.java "$bundle" "$BUNDLE_EXPECTED_UPLOAD_CERT_SHA256"
fi
java -jar "$tmp/bundletool.jar" validate --bundle="$bundle"
java -jar "$tmp/bundletool.jar" dump manifest --bundle="$bundle" --module=base >"$evidence/manifest.xml"
sha256sum "$bundle" >"$evidence/bundle.sha256"
java -jar "$tmp/bundletool.jar" dump config --bundle="$bundle" >"$evidence/bundle-config.json"
python3 - "$bundle" "$evidence" <<'PY'
import json, os, sys, tempfile, subprocess, zipfile
import xml.etree.ElementTree as ET
from pathlib import Path
evidence = Path(sys.argv[2])
root = ET.parse(evidence/"manifest.xml").getroot()
a=lambda name: "{http://schemas.android.com/apk/res/android}"+name
assert root.attrib["package"] == "com.syntesys"
sdk=root.find("uses-sdk")
assert sdk.attrib[a("minSdkVersion")] == "30" and sdk.attrib[a("targetSdkVersion")] == "36"
assert root.find("application").get(a("debuggable"), "false") == "false"
assert any(s.attrib.get(a("name"), "").endswith(".HunterForegroundService") and
           s.attrib.get(a("foregroundServiceType")) in ("dataSync", "0x00000001", "0x1") and
           s.attrib.get(a("exported")) == "false"
           for s in root.findall("./application/service"))
perms={p.get(a("name")) for p in root.findall("uses-permission")}
assert "android.permission.FOREGROUND_SERVICE_DATA_SYNC" in perms
with zipfile.ZipFile(sys.argv[1]) as z:
    if not os.getenv("BUNDLE_EXPECTED_UPLOAD_CERT_SHA256"):
        assert not any(n.upper().startswith("META-INF/") and n.upper().endswith((".SF",".RSA",".DSA",".EC")) for n in z.namelist())
    native = [n for n in z.namelist() if "/lib/" in n and n.endswith(".so")]
    with tempfile.TemporaryDirectory() as tmp:
        for lib in native:
            if not any("/" + abi + "/" in lib for abi in ("arm64-v8a", "x86_64")):
                continue
            path = Path(tmp)/"candidate.so"
            path.write_bytes(z.read(lib))
            ph = subprocess.check_output(["readelf", "-lW", str(path)], text=True)
            load = [line.split() for line in ph.splitlines() if line.strip().startswith("LOAD ")]
            assert load and all(int(row[-1], 0) >= 16384 and
                int(row[1], 0) % 16384 == int(row[2], 0) % 16384 for row in load), lib
if native:
    assert "PAGE_ALIGNMENT_16K" in (evidence/"bundle-config.json").read_text()
version=int(root.attrib[a("versionCode")],0)
assert version > 0
if os.getenv("BUNDLE_EXPECTED_VERSION_CODE"):
    assert version == int(os.environ["BUNDLE_EXPECTED_VERSION_CODE"])
result={"app":"com.syntesys","minSdk":30,"targetSdk":36,"versionCode":version,"unsigned":not bool(os.getenv("BUNDLE_EXPECTED_UPLOAD_CERT_SHA256")),
        "native_libraries":native,"play_upload":False,
        "remaining_external_checks":["Play versionCode comparison/signing", "foreground service declaration and demonstration",
         "physical camera, memory, billing and device acceptance", "Play store privacy/data safety verification"]}
(evidence/"preflight.json").write_text(json.dumps(result, indent=2)+"\n")
print(result)
PY
