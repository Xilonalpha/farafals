from pathlib import Path
for f in sorted(Path('tpf').glob('*305399325*')):
 print(f.name)
 with f.open('rb') as x:
  for hdu in range(2):
   while True:
    block=x.read(2880); cards=[block[i:i+80].decode('ascii','replace') for i in range(0,len(block),80)]
    for c in cards:
     if c.startswith(('TICID','SECTOR','NAXIS1','NAXIS2','TFIELDS','TDIM5','TFORM5','EXTNAME')): print(c)
    if any(c.startswith('END     ') for c in cards):break
