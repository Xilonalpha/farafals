from pathlib import Path
import numpy as np, json, hashlib, sys, tempfile, subprocess
base=Path(__file__).resolve().parent
def classify(a,x,y):
 m=a.mean(0)
 e=a.std(0,ddof=1)/np.sqrt(len(a))
 hits=(m>0)&(m>3*e)&(e>0)
 g=np.where(hits,m,0)
 if hits.sum()<3 or len(a)<3:return len(a),int(hits.sum()),None
 j,i=np.indices((11,11))
 return len(a),int(hits.sum()),float(np.hypot((g*(i.ravel()+1)).sum()/g.sum()-x,(g*(j.ravel()+1)).sum()/g.sum()-y))
def maps(b,tid,p,t0,h,shift):
 def header(off):
  d={}
  for i in range(off,len(b),80):
   s=b[i:i+80].decode('ascii')
   if s[:8].strip()=='END':return d,(i//2880+1)*2880
   if s[8:10]=='= ':d[s[:8].strip()]=s[10:].split(' /')[0].strip().strip("'").strip()
 a,start=header(0);c,data=header(start)
 assert data==25920 and c['NAXIS1']=='2448' and c['NAXIS2']=='19692'
 for d in (a,c):assert d['TICID']==tid and d['SIMDATA']=='F'
 assert a['SECTOR']=='3' and c['TTYPE5']=='FLUX' and c['TTYPE9']=='QUALITY' and c['TDIM5']=='(11,11)'
 assert c['TIMESYS']=='TDB' and c['BJDREFI']=='2457000' and float(c['BJDREFF'])==0
 assert c['RA_OBJ']==c['1CRVL5'] and c['DEC_OBJ']==c['2CRVL5']
 for i,j in [(0,start),(start,data+((2448*19692+2879)//2880)*2880)]:
  assert int(np.frombuffer(b[i:j],dtype='>u4').sum(dtype=np.uint64))%4294967295==0
 x,y=float(c['1CRPX5']),float(c['2CRPX5'])
 t=np.ndarray(19692,'>f8',b,data,(2448,))
 q=np.ndarray(19692,'>i4',b,data+2436,(2448,))
 f=np.ndarray((19692,121),'>f4',b,data+500,(2448,4))
 mask=(q==0)&np.isfinite(t)&np.isfinite(f).all(axis=1)
 phase=(t[mask]-t0)/p-shift
 flux=f[mask].astype(float)
 out=[]
 for k in np.unique(np.floor(phase+.5)):
  u=(phase-k)/h
  parts=[flux[m] for m in ((u>=-1)&(u<1),(u>=-3)&(u<-1.5),(u>=1.5)&(u<3))]
  if min(map(len,parts))>=3:out.append((parts[1].mean(0)+parts[2].mean(0))/2-parts[0].mean(0))
 return x,y,np.array(out).reshape(-1,121)
ids=['25155310','388104525','100100827','150428135','3921749']
def main():
 for tid in ids:
  d=json.loads((base/(tid+'.json')).read_text())
  for label in ('transit','control'):
   a=np.array(d[label]).reshape(-1,121)
   print(tid,label,classify(a,d['x'],d['y']) if len(a)>=3 else (len(a),'insufficient'))
  if '--download' in sys.argv:
   with tempfile.TemporaryDirectory() as tmp:
    path=Path(tmp)/'tp.fits'
    subprocess.run(['curl','-fsSL','-m','100',d['url'],'-o',str(path)],check=True)
    b=path.read_bytes()
    assert hashlib.sha256(b).hexdigest()==d['sha256']
    for label,shift in [('transit',0),('control',.25)]:
     x,y,a=maps(b,tid,*d['ephemeris'],shift)
     assert np.allclose(a,np.array(d[label]).reshape(-1,121),atol=1e-8,rtol=1e-9)
if __name__=='__main__':main()
