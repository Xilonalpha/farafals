set -eu
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
for id in 10838695 3921749 3815360 3816260 10756751;do
name=$(printf 'tess2018263035959-s0003-%016d-0123-s_lc.fits' "$id")
curl -fsSL --max-time 45 -w "$id %{http_code} %{size_download}\n" "https://mast.stsci.edu/api/v0.1/Download/file?uri=mast%3ATESS%2Fproduct%2F$name" -o "$tmp/$id.fits" &
done
wait
cp SHA256SUMS "$tmp/"; (cd "$tmp" && sha256sum -c SHA256SUMS)
