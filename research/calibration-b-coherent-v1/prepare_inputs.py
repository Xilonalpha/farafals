"""Private temporary inputs for the explicitly authorized two public TESS hosts.
No result, raw photometry, input manifest or per-target receipt is printed/uploaded.
All injections artificial; unchanged originals are NOT adjudicated null controls.
Frozen historical waveform/geometry, current experimental runner.
"""
from pathlib import Path
import csv,hashlib,subprocess,sys,concurrent.futures,os
import numpy as np
from astropy.io import fits
from astropy.io.fits.hdu.base import _ValidHDU
assert np.__version__=='2.5.5'
import astropy
assert astropy.__version__=='8.0.3'
D=Path(sys.argv[1]).resolve();D.mkdir(mode=0o700,parents=True,exist_ok=False)
DEPTHS=(0,50,80,120,300,800)
# Only explicitly owner-authorized named PUBLIC archive products, not a population roster.
HOSTS=(
("422389277",1.25,1.2,2854.581772477319,(
 (57,"tess2022273165103-s0057-0000000422389277-0245-s_lc.fits","4fd912dcd5a88836b48cf2d31aebe7dcda49fe688b7be8ee6d1cb9ac7fcd348f",2102400,17985),
 (58,"tess2022302161335-s0058-0000000422389277-0247-s_lc.fits","1782aa16ca9c734f7c4d2d7ee27c94ff330f44b20ccbd1e94bd7137386f91d5f",2027520,18995))),
("416939293",2.75,2.,3507.095553446666,(
 (81,"tess2024196212429-s0081-0000000416939293-0276-s_lc.fits","285bc41c6ea5a7e3eb0eff8afd7742a96349b5daa6b3a1b289e3e5652a7f5dee",1946880,18407),
 (82,"tess2024223182411-s0082-0000000416939293-0278-s_lc.fits","7b7ca636296eea4b26c06f0eb9ba984743f8848c0408932a5c689a35bfa5cdc5",1892160,18132))))
def sha(path):return hashlib.sha256(path.read_bytes()).hexdigest()
def raw_verify(path,hh):
 raw=path.read_bytes()
 assert len(raw)%2880==0
 for h in hh:
  start,end=h._header_offset,h._data_offset+h._data_size
  assert 0<=start<end<=len(raw) and (end-start)%2880==0 and 'CHECKSUM' in h.header
  x=int(np.frombuffer(raw[start:end],dtype='>u4').sum(dtype=np.uint64))
  while x>>32:x=(x&0xffffffff)+(x>>32)
  assert x==0xffffffff
 assert end==len(raw)
def fetch(job):
 tic,product=job
 sec,name,digest,size,n=product
 url=f"https://archive.stsci.edu/missions/tess/tid/s{sec:04d}/"+"/".join(f"{int(tic):016d}"[i:i+4] for i in range(0,16,4))+"/"+name
 dst=D/name
 # One official source route, no retry/fallback, TLS intact. Suppress download details from public log.
 subprocess.run(["curl","--proto","=https","--proto-redir","=https","--fail","--silent","--show-error","--location","--retry","0","--connect-timeout","10","--max-time","25","--max-filesize",str(size),url,"-o",str(dst)],check=True,stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL)
 assert dst.stat().st_size==size and sha(dst)==digest
 with fits.open(dst,memmap=False) as hh:
  hh.verify("exception")
  assert hh[0].header["TICID"]==int(tic) and hh[0].header["SECTOR"]==sec
  assert hh[1].header["TIMESYS"]=="TDB" and hh[1].header["BJDREFI"]==2457000 and hh[1].header["BJDREFF"]==0
  raw_verify(dst,hh)
 return dst
def waveform(t,P0,T14,epoch):
 # Exact prior photometric injection formula, not a transit-search implementation.
 half=T14/48.
 inner=.7*half
 offsets=((np.arange(64)+.5)/64-.5)*120./86400.
 result=np.zeros(t.shape)
 finite=np.isfinite(t)
 for off in offsets:
  q=np.abs((t[finite]+off-epoch+P0/2)%P0-P0/2)
  result[finite]+=np.clip((half-q)/(half-inner),0,1)/len(offsets)
 return result
def inject(host,depth,product):
 tic,p,t14,epoch,_=host
 sec,name,digest,size,n=product
 src=D/name;assert sha(src)==digest
 out=D/f"d{depth:04d}";out.mkdir(exist_ok=True,mode=0o700)
 dst=out/name
 if depth==0:dst.write_bytes(src.read_bytes());assert sha(dst)==digest;return dst
 with fits.open(src,memmap=False) as hh:
  table=hh[1].data
  t=np.asarray(table['TIME'],float);y=np.asarray(table['PDCSAP_FLUX'],float)
  e=np.asarray(table['PDCSAP_FLUX_ERR'],float);q=np.asarray(table['QUALITY'],float)
  good=np.isfinite(t)&np.isfinite(y)&np.isfinite(e)&(e>0)&(q==0)
  med=float(np.median(y[good]));assert med>0 and int(sum(good))==n
  assert abs(float(np.median(np.diff(t[good]))*86400)-120)<2
  expected=y-depth*1e-6*med*waveform(t,p,t14,epoch)
  preserve={k:table[k].copy() for k in ('TIME','PDCSAP_FLUX_ERR','QUALITY','CADENCENO','TIMECORR')}
  dtype=table['PDCSAP_FLUX'].dtype
  table['PDCSAP_FLUX'][:]=expected
  hh[0].header['SYNTHET']=(True,'Private synthetic transit injection; not a NASA observation')
  hh[0].header['INJPPM']=(depth,'Artificial signal nominal depth, ppm')
  hh[0].header.add_history('Post-SPOC synthetic trapezoid injection; Hunter sensitivity study only.')
  # New deterministic serialization timestamp, not old unpublished checksum receipts.
  original=_ValidHDU._get_timestamp;_ValidHDU._get_timestamp=lambda self:"2026-12-25T00:00:00"
  try:hh.writeto(dst,overwrite=False,checksum=True,output_verify='exception')
  finally:_ValidHDU._get_timestamp=original
 with fits.open(dst,memmap=False) as zz:
  zz.verify('exception');raw_verify(dst,zz)
  for k,v in preserve.items():assert np.array_equal(v,zz[1].data[k],equal_nan=True)
  assert np.array_equal(np.asarray(zz[1].data['PDCSAP_FLUX'],float),expected.astype(dtype).astype(float),equal_nan=True)
 assert sha(src)==digest
 return dst
with concurrent.futures.ThreadPoolExecutor(max_workers=4) as pool:
 list(pool.map(fetch,[(h[0],x) for h in HOSTS for x in h[-1]]))
with (D/"pairs.tsv").open('w',newline='') as f:
 writer=csv.writer(f,delimiter="\t",lineterminator="\n")
 for host in HOSTS:
  tic,p,h,epoch,products=host
  for d in DEPTHS:
   a,b=[inject(host,d,x) for x in products]
   writer.writerow([tic,d,p,h,epoch,products[0][0],products[1][0],products[0][-1],products[1][-1],a,sha(a),b,sha(b)])
# Only aggregate engineering status.
print("PUBLIC_ORIGINAL_HASH_AND_LABELLED_INJECTION_CHECKS_PASS; PRODUCTS=4; PAIRS=12; ARTIFICIAL_POSITIVE=10; UNMODIFIED_NOT_NULL=2")
