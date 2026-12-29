#!/usr/bin/env bash
# Run only in a trusted, local signing environment. No network upload.
set -euo pipefail
shopt -s nullglob
cd -- "$(dirname -- "${BASH_SOURCE[0]}")/../.."
[[ $# == 4 ]] || { echo 'Usage: prepare-signed-aab.sh COMMIT PLAY_MAX_VERSION NEW_VERSION UPLOAD_CERT_SHA256' >&2; exit 2; }
commit="$1" max="$2" version="$3" fingerprint="${4//:/}"
[[ "$commit" =~ ^[0-9a-f]{40}$ && "$max" =~ ^(0|[1-9][0-9]{0,9})$ &&
   "$version" =~ ^[1-9][0-9]{0,9}$ && "$fingerprint" =~ ^[0-9A-Fa-f]{64}$ ]] ||
   { echo 'Invalid commit, version code or upload certificate fingerprint.' >&2; exit 2; }
[[ "$(git rev-parse HEAD)" == "$commit" && -z "$(git status --porcelain --untracked-files=normal)" ]] ||
   { echo 'Use a clean checkout of the exact reviewed commit.' >&2; exit 2; }
(( version > max && version <= 2100000000 )) ||
   { echo 'The new versionCode must exceed the Play maximum and be within the Play limit.' >&2; exit 2; }
# Never invoke Gradle or inspect signing material on pending, incomplete, or failed CI.
if ! env -u RELEASE_STORE_FILE -u RELEASE_STORE_PASSWORD -u RELEASE_KEY_ALIAS -u RELEASE_KEY_PASSWORD \
    python3 repair_audit/final_release/audit-ci.py --require-sintesys-matrix "$commit" >/dev/null; then
    echo "Signing blocked: required exact-commit CI is not fully verified." >&2
    printf 'Inspect: python3 repair_audit/final_release/audit-ci.py --require-sintesys-matrix %s\n' "$commit" >&2
    exit 3
fi
: "${RELEASE_STORE_FILE:?Use the authorized upload key in the signing environment}"
: "${RELEASE_STORE_PASSWORD:?Missing store password}"
: "${RELEASE_KEY_ALIAS:?Missing upload key alias}"
: "${RELEASE_KEY_PASSWORD:?Missing upload key password}"
[[ "$RELEASE_STORE_FILE" == /* && -r "$RELEASE_STORE_FILE" ]]
# Keep keys and passwords out of Gradle and the networked validator.
without_signing=(env -u RELEASE_STORE_FILE -u RELEASE_STORE_PASSWORD -u RELEASE_KEY_ALIAS -u RELEASE_KEY_PASSWORD)
verifier=repair_audit/planet_hunter/verify-release-bundle.sh
out=.release-output
published="$out/syntesys-$commit-v$version.aab"
if [[ -e "$published" || -L "$published" ]]; then
    echo 'An official bundle for this commit and version already exists; preserve it before rebuilding.' >&2
    exit 4
fi
# Remove stale unsigned output before the release build; keep all test gates.
"${without_signing[@]}" bash ./gradlew :app:clean :app:testDebugUnitTest :app:lintRelease :app:bundleRelease \
    "-PplayVersionCode=$version" --no-configuration-cache
bundles=(app/build/outputs/bundle/release/*.aab)
test "${#bundles[@]}" -eq 1
unsigned="${bundles[0]}"
# Refuse to sign if a tracked change or different revision appeared during the build.
[[ "$(git rev-parse HEAD)" == "$commit" ]] && git diff --quiet && git diff --cached --quiet
umask 077
mkdir -p -- "$out"
stage=$(mktemp -d "$out/.signing-XXXXXX")
trap 'rm -rf -- "$stage"' EXIT
"${without_signing[@]}" -u BUNDLE_EXPECTED_UPLOAD_CERT_SHA256 BUNDLE_EXPECTED_VERSION_CODE="$version" \
    BUNDLE_EVIDENCE_DIRECTORY="$stage/unsigned-evidence" bash "$verifier" "$unsigned"
candidate="$stage/candidate.aab"
jarsigner -keystore "$RELEASE_STORE_FILE" -storepass:env RELEASE_STORE_PASSWORD \
    -keypass:env RELEASE_KEY_PASSWORD -signedjar "$candidate" "$unsigned" "$RELEASE_KEY_ALIAS"
"${without_signing[@]}" BUNDLE_EXPECTED_UPLOAD_CERT_SHA256="${fingerprint^^}" BUNDLE_EXPECTED_VERSION_CODE="$version" \
    BUNDLE_EVIDENCE_DIRECTORY="$stage/signed-evidence" bash "$verifier" "$candidate"
# Same filesystem; no partially signed file or overwrite is published.
ln -- "$candidate" "$published"
sha256sum -- "$published"
