from pathlib import Path
import math
raw=[line.split('\t') for line in Path('tls.log').read_text().splitlines() if line.startswith('RECEIPT\t')]
expected={line.split('\t')[0] for line in Path('bounds.tsv').read_text().splitlines()}
assert len(raw)==len(expected) and {r[1] for r in raw}==expected
for r in raw:
    assert all(math.isfinite(float(x)) for x in r[3:12])
    assert float(r[3])>0 and float(r[5])>0
print('\n'.join('\t'.join([r[1],'2',*(['0']*6),r[3],r[4],repr(float(r[5])*24),r[6]]) for r in sorted(raw,key=lambda v:v[1])))
