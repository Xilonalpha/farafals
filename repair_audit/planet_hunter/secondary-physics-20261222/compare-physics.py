"""Independent scalar DV and photon-bandpass oracle on measured replay output."""
import csv,math,sys
from pathlib import Path
p=Path(sys.argv[1])
stars={x['tic']:x for x in csv.DictReader(open(p/'stars.tsv'),delimiter='\t')}
band=[tuple(map(float,l.split(','))) for l in open(sys.argv[2]) if l.strip() and not l.startswith('#')]
def integ(T):
 def f(w,t):
  a=1.438776877e7/(w*T)
  return 0 if a>709 else t/(w/1000)**4/math.expm1(a)
 return sum((b[0]-a[0])*(f(*a)+f(*b))/2 for a,b in zip(band,band[1:]))
def check(name):
 n=0;worst=0
 for r in csv.DictReader(open(p/name),delimiter='\t'):
  if r['AgProxy']=='null':continue
  st=stars[r['tic']];M=float(st['mass']);R=float(st['rad']);T=float(st['Teff']);P=float(r['P']);D=float(r['BsecDepth'])/1e6;primary=float(r['depthPpm'])/1e6
  a=(1.3271244e20*M*(P*86400/2/math.pi)**2)**(1/3)/6.957e8/R
  ag=D*a*a/primary
  rp=math.sqrt(primary)*R*6.957e8/6.3781e6
  tbol=T*(D/primary)**.25;teq=T*.7**.25/math.sqrt(2*a)
  sf=integ(T);target=D/(1-D)/primary*sf
  lo,hi=0,T
  while integ(hi)<target:hi*=2
  for _ in range(80):
   mid=(lo+hi)/2
   if integ(mid)<target:lo=mid
   else:hi=mid
  tbright=(lo+hi)/2
  day=T*(2/3)**.25/math.sqrt(a)
  flux=primary*(integ(day)/sf+1/(a*a));env=flux/(1+flux)*1e6
  for k,v in [('AgProxy',ag),('RplanetBoxEarth',rp),('TbolometricProxy',tbol),('Teq03',teq),('TessBrightness',tbright),('TessEnvelopePpm',env)]:
   got=float(r[k]);worst=max(worst,abs(got-v)/max(1,abs(v)));assert math.isclose(got,v,rel_tol=1e-10,abs_tol=1e-10),(name,r['tic'],k,got,v)
   n+=1
 return n,worst
for name in ['secondary-results-final.tsv','regression-results-final.tsv']:print(name,check(name))
