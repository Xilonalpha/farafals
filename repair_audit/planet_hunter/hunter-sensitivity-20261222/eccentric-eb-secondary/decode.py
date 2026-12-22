import sys,hashlib,pathlib,struct
import numpy as np
from astropy.io import fits
side=sys.argv[1]
for line in open(side+'-receipts.tsv'):
 r=line.strip().split('\t'); kic,side,q,name=r[:4];p=pathlib.Path('fits')/name
 try:
  assert len(r)==7 and hashlib.sha256(p.read_bytes()).hexdigest()==r[4]
  with fits.open(p,checksum=False,memmap=True) as hdus:
   # Astropy 8.0.3 verify_checksum sets datasum=0 when DATASUM card is absent.
   # Kepler DR25 CHECKSUM is valid over the full padded HDU; verify independently.
   raw=p.read_bytes()
   for hdu in hdus:
    info=hdu.fileinfo(); raw_hdu=raw[info['hdrLoc']:info['datLoc']+info['datSpan']]
    assert 'CHECKSUM' in hdu.header and len(raw_hdu)%2880==0
    total=sum(v[0] for v in struct.iter_unpack('>I',raw_hdu))
    while total>>32: total=(total&0xffffffff)+(total>>32)
    assert total==0xffffffff and hdu._calculate_checksum(hdu._calculate_datasum())==hdu.header['CHECKSUM'],name
   a=hdus[0].header; h=hdus['LIGHTCURVE']; b=h.header
   assert a['TELESCOP'].strip().upper()=='KEPLER' and b['TELESCOP'].strip().upper()=='KEPLER' and a['KEPLERID']==b['KEPLERID']==int(kic) and a['QUARTER']==int(q)
   assert a['OBSMODE'].strip().lower()=='long cadence' and b['TIMESYS'].strip()=='TDB' and b['TIMEREF'].strip()=='SOLARSYSTEM' and b['BJDREFI']==2454833 and b['BJDREFF']==0.0 and b['TIMEUNIT'].strip()=='d' and 0.0203<b['TIMEDEL']<0.0206
   assert h.columns['TIME'].unit.strip()=='BJD - 2454833' and h.columns['PDCSAP_FLUX'].unit.strip()=='e-/s' and h.columns['PDCSAP_FLUX_ERR'].unit.strip().startswith('e-/s')
   t=np.asarray(h.data['TIME'],float); y=np.asarray(h.data['PDCSAP_FLUX'],float); dy=np.asarray(h.data['PDCSAP_FLUX_ERR'],float); qual=h.data['SAP_QUALITY']; cid=h.data['CADENCENO']; valid=(qual==0)&np.isfinite(t)&np.isfinite(y)&np.isfinite(dy)&(dy>0)
   tt=t[valid]-2167; yy=y[valid]; ee=dy[valid]; cc=cid[valid]; assert len(tt)>0 and np.all(np.diff(tt)>0) and len(np.unique(cc))==len(cc)
   dest=pathlib.Path('fits')/(name+'.tsv');np.savetxt(dest,np.column_stack([tt,yy,ee]),fmt='%.17g',delimiter='\t')
   print('\t'.join(map(str,[kic,side,q,name,r[4],len(t),int(np.sum(qual==0)),len(tt),b['TIMEDEL'],float(tt[0]),float(tt[-1]),str(a.get('DATA_REL','UNKNOWN')),hashlib.sha256(dest.read_bytes()).hexdigest(),str(a.get('PROCVER','UNKNOWN')),str(a.get('CROWDSAP','UNKNOWN'))])),flush=True)
 except Exception as e: print(f'{kic}\t{side}\t{q}\t{name}\tDECODE_FAILURE\t{type(e).__name__}\t{e}',flush=True)
