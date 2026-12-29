"""Count retained catalog signatures. This is a stress test, not a null distribution."""
import csv
import json
from pathlib import Path

root = Path(__file__).resolve().parent
sample = [json.loads(row) for row in (root.parent / 'rc123_observed/holdout/observed.jsonl').read_text().splitlines()]
assert len(sample) == 120
for product, hours in [('control',6), ('control',12), ('control',24), ('paired',12), ('paired',0)]:
    with (root / (product+'.tsv')).open() as stream:
        subset = [row for row in csv.reader(stream, delimiter='\t') if int(row[1]) == hours]
    data = {row[0]:row for row in subset}
    assert len(data) == len(subset) == 179
    for fp in (False, True):
        ratios = [float(data[r['file']][3])/r['pl_orbper'] for r in sample
                  if ('toi' in r) == fp and data[r['file']][2] == 'true']
        counts = [sum(abs(x/factor-1) < 0.01 for x in ratios) for factor in (1,0.5,2)]
        print(product,hours,'FP' if fp else 'host',len(ratios),*counts)
