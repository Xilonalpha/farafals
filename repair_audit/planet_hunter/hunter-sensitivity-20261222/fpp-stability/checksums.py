from astropy.io import fits
from pathlib import Path
print('file\thdu\tDATASUM_check\tCHECKSUM_check')
for p in sorted(Path('fits').glob('*')):
 with fits.open(p,checksum=False) as hd:
  for h in hd: print(p.name,h.name,h.verify_datasum(),h.verify_checksum(),sep='\t')
