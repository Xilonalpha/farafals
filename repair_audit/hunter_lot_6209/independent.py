from pathlib import Path
from astropy.io import fits
import numpy as np, gzip,json
from hashlib import sha256
import sys
repo = Path(__file__).resolve().parents[2]
root = Path(sys.argv[1])
pinned = {
    "tess2021336043614-s0046-0000000110996418-0217-s_tp.fits": "6bdd37587fdc9715ff595b01dd693563b0bea3fc327077bb3c73a08c0f9c7ae4",
    "tess2021337012456-s0046-s0046-0000000110996418-00547_dvt.fits": "f092f6a0cbccdca1ae578d6528798f22d4dd230885d22abf99b13c919db7d60c",
    "tess2025258001959-s0097-0000000030110465-0294-a_fast-lc.fits": "24a8fe50bdbcd70fdb146179d8256032ee11892dbb30fbde893b04b22feb5f84",
}
for name,digest in sorted(pinned.items()):
 path = root / name
 assert sha256(path.read_bytes()).hexdigest() == digest, name
 with fits.open(path,memmap=True) as hdus:
  hdus.verify('exception')
  check=[(h.name,h.verify_checksum(),h.verify_datasum()) for h in hdus]
  print(check)
  blob=path.read_bytes()
  for h in hdus:
   if "CHECKSUM" not in h.header: continue
   off=h.fileinfo(); raw=blob[off["hdrLoc"]:off["datLoc"]+off["datSpan"]]; summed=int(np.frombuffer(raw,dtype=">u4").sum(dtype="uint64"));
   while summed>>32: summed=(summed&0xffffffff)+(summed>>32)
   print("raw integral",h.name,hex(summed)); assert summed==0xffffffff
  print(path.name,path.stat().st_size,sha256(path.read_bytes()).hexdigest(),check)
  if path.name.endswith('fast-lc.fits'):
   h=hdus['LIGHTCURVE']; d=h.data
   mask=(d['QUALITY']==0)&np.isfinite(d['TIME'])&np.isfinite(d['PDCSAP_FLUX'])
   assert len(d)==236011 and mask.sum()==194955
   assert np.all(np.isfinite(d['PDCSAP_FLUX_ERR'][mask])&(d['PDCSAP_FLUX_ERR'][mask]>0))
   print('accepted',mask.sum(),'time ref',h.header['BJDREFI'],h.header['TIMESYS'],'flux unit',h.columns['PDCSAP_FLUX'].unit)
  if path.name.endswith('dvt.fits'):
   d=hdus['TCE_1'].data
   j=json.loads(gzip.decompress((repo/'app/src/test/resources/xilon/s0046/table.json.gz').read_bytes()))['data']
   mask=np.isfinite(d['PHASE'])&np.isfinite(d['LC_DETREND'])
   jmask=np.array([r['PHASE'] is not None and r['LC_DETREND'] is not None for r in j])
   assert len(j)==len(d) and np.array_equal(mask,jmask)
   for field in ('PHASE','LC_DETREND','MODEL_INIT'):
    np.testing.assert_array_equal(d[field][mask].astype('float64'), np.array([r[field] for r,k in zip(j,jmask) if k]))
   print('DVT matched rows',mask.sum(),'from',len(d),'all archive times remain outside JSON projection')
