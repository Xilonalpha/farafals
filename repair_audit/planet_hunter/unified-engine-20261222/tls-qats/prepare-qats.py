import csv,sys,pathlib,hashlib
import numpy as np
from astropy.io import fits
root=pathlib.Path(sys.argv[1])
rows={r['tic']:r for r in csv.DictReader(open(root/'manifest.tsv'),delimiter='\t')}
for tic in ('103633434','178352046'):
 r=rows[tic]; p=root/'data'/r['fileA'];assert hashlib.sha256(p.read_bytes()).hexdigest()==r['shaA']
 a=np.loadtxt(root/'A'/f'{tic}.tsv')
 with fits.open(p) as h:
  assert str(h[0].header['TICID'])==tic
  d=h[1].data
  t=np.asarray(d['TIME'],dtype=float);k=np.asarray(d['CADENCENO'],dtype=np.int64)
  i={float(x):int(y) for x,y in zip(t,k) if np.isfinite(x)}
 assert len(set(i.values()))==len(i)
 raw=np.array([i[x] for x in a[:,0]],dtype=np.int64)
 assert np.all(np.diff(raw)>0)
 origin=int(raw[0]); idx=raw-origin; n=int(idx[-1]+1)
 assert n<len(a)*3
 med=np.median(a[:,1]); sigma=1.4826*np.median(np.abs(a[:,1]-med)); assert sigma>0
 vec=np.zeros(n); mask=np.zeros(n,dtype='int')
 vec[idx]=(a[:,1]-med)/sigma; mask[idx]=1
 np.savetxt(root/f'qats-{tic}.dat',vec,fmt='%.17g')
 np.savetxt(root/f'qats-{tic}-observed-mask.dat',mask,fmt='%i')
 delta=(a[:,0]-a[0,0])*1440-idx*2
 print(tic,origin,n,len(a),n-len(a),sigma*1e6,max(abs(delta)),sep='\t')
