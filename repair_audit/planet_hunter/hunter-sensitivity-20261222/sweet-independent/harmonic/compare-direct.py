"""Reproduce actual original-Astropy vs Kotlin fixed-box/harmonic comparison.
Input each sealed result JSON and corresponding FITS folder, verified SHA;
missing FITS may be downloaded from the original official URLs.
"""
import json,sys,hashlib,subprocess,concurrent.futures,os
from pathlib import Path
import numpy as np
from astropy.io import fits
from astropy.timeseries import BoxLeastSquares
def compare(r,folder):
 rec=r['source'];path=folder/rec['filename']
 if not path.exists():
  folder.mkdir(exist_ok=True,parents=True)
  subprocess.run(['curl','-fsSL','--proto','=https','--max-time','90','--retry','2',rec['source'],'-o',str(path)],check=True)
 assert hashlib.sha256(path.read_bytes()).hexdigest()==rec['sha']
 with fits.open(path,memmap=True) as hd:
  assert int(hd[0].header['TICID'])==int(r['tic']) and int(hd[0].header['SECTOR'])==int(r['sector'+r['side']])
  h=hd[1].header;assert h['TIMESYS']=='TDB' and h['BJDREFI']==2457000 and h.get('BJDREFF',0)==0
  z=hd[1].data;t=np.array(z['TIME'],float);f=np.array(z['PDCSAP_FLUX'],float);err=np.array(z['PDCSAP_FLUX_ERR'],float);quality=np.array(z['QUALITY'],int)
 keep=np.isfinite(t)&np.isfinite(f)&np.isfinite(err)&(err>0)&(quality==0)
 t=t[keep];f=f[keep];err=err[keep];assert np.all(np.diff(t)>0)
 assert len(t)==rec['validRows'];med=np.median(f);assert med>0
 p=r['period'];e=r['epoch'];d=r['durationDays']
 stats=BoxLeastSquares(t,f/med,dy=err/med).compute_stats(p,d,e)
 expected=np.array([len(t),sum(stats['per_transit_count']),stats['depth'][0]*1e6,stats['depth'][1]*1e6,stats['harmonic_amplitude']*1e6,stats['harmonic_delta_log_likelihood']],float)
 serial=''.join(f'{x:.17g}\t{y:.17g}\t{z:.17g}\n' for x,y,z in zip(t,f,err))
 cmd=['java','-cp',os.environ['HARMONIC_CP'],'com.synthesis.engine.xilon.HarmonicReplayKt',str(p),str(e),str(d)]
 actual=np.array(list(map(float,subprocess.run(cmd,input=serial,text=True,capture_output=True,check=True).stdout.strip().split('\t'))))
 assert tuple(actual[:2])==tuple(expected[:2])
 assert np.max(abs(actual[2:5]-expected[2:5]))<1e-6
 assert abs(actual[5]-expected[5])<max(1e-5,abs(expected[5])*1e-11)
 return dict(tic=r['tic'],label=r['class'],split=r['split'],side=r['side'],source=rec,period=p,epoch=e,durationDays=d,actual=actual.tolist(),original=expected.tolist(),absoluteError=abs(actual-expected).tolist())
out=[]
for k in range(1,len(sys.argv),2):
 rows=json.loads(Path(sys.argv[k]).read_text());folder=Path(sys.argv[k+1])
 with concurrent.futures.ThreadPoolExecutor(max_workers=4) as pool:
  out.extend(pool.map(lambda r:compare(r,folder),rows))
Path('comparison-direct.json').write_text(json.dumps(out,indent=2)+'\n')
print('verified',len(out),'max error',np.max(np.array([r['absoluteError'] for r in out]),axis=0))
