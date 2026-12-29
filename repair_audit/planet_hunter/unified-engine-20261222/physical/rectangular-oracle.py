"""Independent array/analytic Gaussian reference for the two real 11x13 files.
No Kotlin code executed inside this reference; all observational bytes same.
"""
import csv, math, pathlib, numpy as np
from scipy.special import ndtr
def read_header(f):
 h={}
 while 1:
  block=f.read(2880); assert len(block)==2880
  for i in range(0,2880,80):
   card=block[i:i+80].decode('ascii');key=card[:8].strip()
   if key=='END':return h
   if card[8:10]=='= ':h[key]=card[10:].split(' /')[0].strip().strip("'").strip()
def audit(r):
 f=pathlib.Path('tpf',r['filename'])
 with f.open('rb') as stream:
  first=read_header(stream);h=read_header(stream);offset=stream.tell()
  count=int(h['NAXIS2']);rowlen=int(h['NAXIS1']);w,hgt=11,13;n=w*hgt
  assert h['TDIM5']=='(11,13)' and h['TUNIT1']=='BJD - 2457000, days' and h['TIMESYS']=='TDB'
  assert float(h['BJDREFI'])==2457000 and float(h['BJDREFF'])==0 and float(h.get('TIMEZERO',0))==0
  dtype=np.dtype({'names':['t','flux','q'], 'formats':['>f8',('>f4',(n,)),'>i4'],'offsets':[0,16+4*n,16+20*n],'itemsize':rowlen})
  data=np.memmap(f,dtype=dtype,mode='r',offset=offset,shape=(count,))
  stream.seek(offset+math.ceil(count*rowlen/2880)*2880)
  maskhdr=read_header(stream);assert int(maskhdr['NAXIS1'])==w and int(maskhdr['NAXIS2'])==hgt
  mask=np.frombuffer(stream.read(math.ceil(4*n/2880)*2880),dtype='>i4',count=n)
  collected=(mask&1)!=0;optimal=(mask&2)!=0
  x,y=map(float,[h['1CRPX5'],h['2CRPX5']])
  xx=np.arange(n)%w+1;yy=np.arange(n)//w+1
  cap=np.sum((ndtr((xx[optimal]+.5-x)/.75)-ndtr((xx[optimal]-.5-x)/.75))*
             (ndtr((yy[optimal]+.5-y)/.75)-ndtr((yy[optimal]-.5-y)/.75)))
  good=np.isfinite(data['t'])&(data['q']==0)&np.any(np.isfinite(data['flux']),axis=1)
  t=np.asarray(data['t'][good],dtype=float);flux=np.asarray(data['flux'][good],dtype=float)
  p=float(r['period']);epoch=float(r['epoch']);half=float(r['durationHours'])/48/p
  control=.25 if 6*half<.25 else .5 if 6*half<.5 else np.nan
  assert np.isfinite(control)
  def images(shift):
   phase=(t-epoch)/p-shift;cyc=np.floor(phase+.5).astype(np.int64);u=(phase-cyc)/half
   result=[]
   for k in np.unique(cyc):
    se=[];means=[]
    for lo,hi in [(-1,1),(-3,-1.5),(1.5,3)]:
     a=(cyc==k)&(u>=lo)&(u<hi)
     if a.sum()<3:break
     means.append(np.mean(u[a]));se.append(np.mean(flux[a],axis=0))
    if len(se)!=3:continue
    inside,pre,post=means
    if not pre<inside<post:continue
    wt=(inside-pre)/(post-pre);d=(1-wt)*se[1]+wt*se[2]-se[0];d[~collected]=np.nan
    if np.isfinite(d).sum()>=3:result.append(d)
   return np.array(result)
  def offset_of(img):
   if len(img)<3:return None
   ok=np.all(np.isfinite(img),axis=0);m=np.mean(img[:,ok],axis=0);err=np.std(img[:,ok],axis=0,ddof=1)/np.sqrt(len(img))
   sel=(err>0)&(m>3*err)
   if sel.sum()<3:return None
   vx=np.sum(xx[ok][sel]*m[sel])/np.sum(m[sel]);vy=np.sum(yy[ok][sel]*m[sel])/np.sum(m[sel])
   return math.hypot(vx-x,vy-y)
  sig=images(0);ctrl=images(control)
  return [r['filename'],count,len(t),len(sig),len(ctrl),offset_of(sig),offset_of(ctrl),int(optimal.sum()),cap]
rows=[r for r in csv.DictReader(open('frozen-tpf.tsv'),delimiter='\t') if r['tic']=='305399325']
kotlin={r['file']:r for r in csv.DictReader(open('rectangular-results.tsv'),delimiter='\t')}
with open('rectangular-oracle.tsv','w') as f:
 out=csv.writer(f,delimiter='\t');out.writerow(['filename','rows','usable','signalWindows','controlWindows','offset','controlOffset','optimalPixels','analyticGaussianCapture','offsetDifference','captureDifference'])
 for r in rows:
  a=audit(r);k=kotlin[a[0]]
  assert a[1:5]==[int(k[x]) for x in ('totalRows','qualityRows','signalWindows','controlWindows')]
  assert a[7]==int(k['optimalPixels'])
  assert a[6] is None and k['controlOffset']=='null'
  delta=abs(a[5]-float(k['offset']));cap=abs(a[8]-float(k['capture']))
  assert delta<1e-8 and cap<1e-12
  out.writerow(a+[delta,cap])
