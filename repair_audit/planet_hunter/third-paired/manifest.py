import csv
from pathlib import Path
p=Path(__file__).parent
rows=lambda name:list(csv.DictReader((p/name).open(),delimiter='\t'))
sha={r['file']:r['sha256'] for r in rows('FITS_SHA256.tsv')}
with (p/'manifest.tsv').open('w') as f:
 w=csv.writer(f,delimiter='\t',lineterminator='\n')
 w.writerow('tic sectorA sectorB fileA fileB shaA shaB'.split())
 for r in rows('selection.tsv'):
  w.writerow([r[k] for k in 'tic sectorA sectorB fileA fileB'.split()]+[sha[r['file'+x]] for x in 'AB'])
