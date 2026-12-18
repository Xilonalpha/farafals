set -eu
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
while read -r name;do
curl -fsSL --max-time 40 -w "$name %{http_code}\n" "https://mast.stsci.edu/api/v0.1/Download/file?uri=mast%3ATESS%2Fproduct%2F$name" -o "$tmp/$name" &
done <products.txt
wait
cp SHA256SUMS "$tmp/"; (cd "$tmp" && sha256sum -c SHA256SUMS)
