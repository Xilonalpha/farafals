from pathlib import Path
import csv,time,hashlib
d=Path('/tmp/sint-hunter-science/wotan-blind')
wait=time.monotonic()+240
while time.monotonic() < wait:
 raw=(d/'astropy-nominees.tsv').read_text().splitlines()
 if len(raw)==16:break
 time.sleep(2)
else:raise RuntimeError('Astropy incomplete; no heldout run')
rows=list(csv.DictReader((d/'manifest.tsv').open(),delimiter='\t'))
raw=(d/'astropy-nominees.tsv').read_text()
k=(d/'kotlin.tsv').read_text().splitlines()
assert len(k)==15 and len(rows)==15
assert {x.split('\t')[0] for x in k}=={x['tic'] for x in rows}
assert {x['tic'] for x in csv.DictReader(raw.splitlines(),delimiter='\t')}=={x['tic'] for x in rows}
with (d/'frozen-nominees.tsv').open('x') as out:
 out.write(raw)
 for line in k:
  x=line.split('\t'); assert x[6]!='null'
  out.write('\t'.join([x[0],'WOTAN_KOTLIN',*x[6:10],'NA','NA','NA'])+'\n')
sha=hashlib.sha256((d/'frozen-nominees.tsv').read_bytes()).hexdigest()
(d/'frozen-before-B.sha256').write_text(sha+'  frozen-nominees.tsv\n')
print('FROZEN BEFORE B',sha)
