#!/bin/bash
set -euo pipefail
export LC_ALL=C
endpoint=https://mast.stsci.edu/vo-tap/api/v0.1/gaiadr3/sync
for name in ASTRO BRIDGE_COUNT BRIDGE; do
 test ! -e "$name.REQUEST_STARTED"; echo 'one public request' > "$name.REQUEST_STARTED"
 curl -sS -L --max-time 70 --max-filesize 5000000 -D "$name.headers" -o "$name.csv" --data-urlencode "QUERY@$name.adql" --data-urlencode 'REQUEST=doQuery' --data-urlencode 'LANG=ADQL' --data-urlencode 'RESPONSEFORMAT=csv' --data-urlencode 'MAXREC=20000' -w 'http=%{http_code} bytes=%{size_download} seconds=%{time_total}\n' "$endpoint" > "$name.transfer"
 cat "$name.transfer"; grep -q '^http=200 ' "$name.transfer" || exit 1
 python - "$name" <<'PY'
import sys,csv,pathlib
n=sys.argv[1];r=csv.DictReader(pathlib.Path(n+'.csv').open());rows=list(r)
if n=='ASTRO':assert len(rows)==221 and 'source_id'in r.fieldnames and len({int(x['source_id'])for x in rows})==221
elif n=='BRIDGE_COUNT':assert r.fieldnames==['n'] and len(rows)==1 and 0<int(rows[0]['n'])<=20000
else:
 c=list(csv.DictReader(open('BRIDGE_COUNT.csv')))[0]['n'];assert len(rows)==int(c) and len({(int(x['dr2_source_id']),int(x['dr3_source_id']))for x in rows})==len(rows)
print(n,'rows',len(rows))
PY
 sleep 2
done
