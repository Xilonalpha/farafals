"""Independent validation of the published WASP-39 b NIRSpec/G395H IPAC table."""
from pathlib import Path
import hashlib, json, math, sys
p=Path(sys.argv[1])
b=p.read_bytes()
assert hashlib.sha256(b).hexdigest()=="673864e0da003115352d832c686a6b50abb975f21b6b6368fee61f771ce2a7a8"
lines=b.decode('ascii').splitlines()
meta={line[1:].split('=',1)[0].strip():line.split('=',1)[1].strip()
      for line in lines if line.startswith('\\') and '=' in line}
assert meta['PL_NAME']=='WASP-39 b' and meta['SPEC_TYPE']=='Transmission' and 'G395H' in meta['INSTRUMENT']
header=[line for line in lines if line.startswith('|')]
assert len(header)==4
names,types,units,_=([q.strip() for q in line.split('|')[1:-1]] for line in header)
assert units[names.index('CENTRALWAVELNG')]=='microns' and units[names.index('PL_TRANDEP')]=='%'
keys=['CENTRALWAVELNG','BANDWIDTH','PL_TRANDEP','PL_TRANDEPERR1','PL_TRANDEPERR2','PL_TRANDEPLIM']
bounds=[j for j,c in enumerate(header[0]) if c=='|']
indices=[names.index(x) for x in keys]
def row(line):
    cols=[float(line[bounds[i]+1:bounds[i+1]]) for i in indices]
    return cols
rows=[row(line) for line in lines if line.strip() and line[0] not in '\\|']
assert len(rows)==344
assert all(all(math.isfinite(x) for x in h) and h[0]>0 and h[1]>0 and 0<h[2]<100 and h[3]>0 and h[4]<0 and h[5]==0 for h in rows)
assert all(x[0]<y[0] for x,y in zip(rows,rows[1:]))
a=rows[0]
print(json.dumps(dict(rows=len(rows),minimum_um=rows[0][0],maximum_um=rows[-1][0],first_depth_ppm=a[2]*1e4,
    first_err_plus_ppm=a[3]*1e4,first_err_minus_ppm=abs(a[4])*1e4,reference=meta['REFERENCE']),sort_keys=True))
