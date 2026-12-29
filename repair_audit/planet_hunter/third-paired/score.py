"""One vote per TIC and trend. Full numeric acceptance is separate from period match."""
import csv
from pathlib import Path
import sys
p = Path(__file__).parent
if '--holdout' in sys.argv: p = p / 'holdout'
def read(name):
    with (p/name).open() as f:
        return list(csv.DictReader(f, delimiter='\t'))
rows = read('run-gates.tsv')
selection = read('selection.tsv')
assert len(selection) == len(set(r['tic'] for r in selection)) == (9 if '--holdout' in sys.argv else 10)
assert len(rows) == (51 if '--holdout' in sys.argv else 60)
for trend in ('ORIGINAL','ALTERNATE'):
    for target in selection:
        tests = [r for r in rows if r['tic']==target['tic'] and r['searchTrend']==trend]
        if '--holdout' in sys.argv and target['tic']=='466884459' and trend=='ALTERNATE':
            assert not tests
            print(trend, target['label'], 'UNAVAILABLE')
            continue
        assert {r['band'] for r in tests} == {'STANDARD','SHORT','ULTRA'}
        def correct(r):
            return abs(float(r['period'])/float(target['referencePeriod']) - 1) <= .01
        print(trend, target['label'], 'period', any(map(correct,tests)),
              'numeric', any(r['fullNumeric']=='true' for r in tests),
              'both',any(correct(r) and r['fullNumeric']=='true' for r in tests))
