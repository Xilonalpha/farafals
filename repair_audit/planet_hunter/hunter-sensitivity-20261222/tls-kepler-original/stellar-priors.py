import sys,csv,pathlib,math
from astropy.io import fits
out=pathlib.Path('stellar-priors.tsv'); groups={}
for root in ('../fits','../eb/fits'):
 for f in sorted(pathlib.Path(root).glob('*llc.fits')):
  if not any(x in f.name for x in ('2009350155506','2010078095331')):continue
  h=fits.getheader(f); k=h['KEPLERID']; groups.setdefault(k,[]).append((h['RADIUS'],h['LOGG'],h['TEFF'],h['FEH'],f.name))
gsun=1.3271244e20/(6.957e8)**2*100
with out.open('w') as fo:
 w=csv.writer(fo,delimiter='\t',lineterminator='\n');w.writerow(['kic','Rsol','logg_cgs','Msol_inferred','teff_K','FeH','files'])
 for k,rs in sorted(groups.items()):
  assert len(rs)==2 and rs[0][:4]==rs[1][:4]
  R,g,T,F,_=rs[0];assert R>0 and math.isfinite(g);w.writerow([k,R,g,10**g/gsun*R**2,T,F,','.join(x[-1] for x in rs)])
