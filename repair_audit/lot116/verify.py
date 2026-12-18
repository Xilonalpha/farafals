from pathlib import Path
import json,hashlib
d=Path('/tmp/t116')
rows=[json.loads(line) for line in open('results.jsonl')]+[json.load(open(f)) for f in Path('.').glob('follow*.json')]+[r for r in json.load(open('extra.json')) if r]
for r in rows:assert hashlib.sha256((d/r['file']).read_bytes()).hexdigest()==r['sha256']
print(len(set(r['file'] for r in rows)),'unique verified FITS')
