from pathlib import Path
from math import floor
from itertools import product
from collections import Counter
# Controlled fixtures, period 1 d, epoch 0, depth 1%, sigma 0.1%, baseline zero.
def count(rows):
 c=Counter()
 for t,drop in dict(rows).items():
  k=floor(t+.5)
  if -.05<=t-k<.05 and drop>=max(.002,.25*.01): c[k]+=1
 return sum(v>=2 for v in c.values())
for states in product(range(4),repeat=5):
 rows=[]
 for k,n in enumerate(states):
  rows.extend([(k+j*.01,.01 if j<n else .0001) for j in range(3)])
 assert count(rows+rows)==sum(n>=2 for n in states)
root=Path(__file__).resolve().parents[2]/'app/src/main'
def src(n):return next(root.rglob(n+'.kt')).read_text()
assert 'distinctEpochs >= 2' in src('TessFitsLightCurveEngine')
assert 'fitsResult.blsSde)}σ' not in src('RealVettingAndFitsCards')
assert 'needsCatalogReview(archivalMatch.status, periodMatchesArchive)' in src('XilonTransitDetector')
assert 'header_tic_verified' in src('RealVettingPdfExporter')
print('PASS: 1024 synthetic epoch combinations and 4 source checks')
