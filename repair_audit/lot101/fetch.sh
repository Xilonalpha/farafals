set -eu
cd "$(dirname "$0")"
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
base='https://mast.stsci.edu/api/v0.1/Download/file?uri=mast%3ATESS%2Fproduct%2F'
curl -fsSL --max-time 60 "${base}tess2018206045859-s0001-0000000150428135-0120-s_lc.fits" -o "$tmp/sample.fits"
curl -fsSL --max-time 60 "${base}tess2018263035959-s0003-0000000150428135-0123-s_lc.fits" -o "$tmp/sector3.fits"
sha256sum -c SHA256SUMS
cp SHA256SUMS "$tmp/"
(cd "$tmp" && sha256sum -c SHA256SUMS)
