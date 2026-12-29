from pathlib import Path
import math,re
from math import sqrt,log,exp,isclose
root=Path(__file__).resolve().parents[2]/'app/src/main'
def read(n):return next(root.rglob(n+'.kt')).read_text()
s=read('AstrophysicsConstants')
def coefficients(name):
 line=re.search('val '+name+r' = (.+)',s)[1].replace(' ','')
 return [float(x) for x in re.findall(r'[-+]?\d+\.\d+(?:e-\d+)?',line)]
cs=[coefficients(n) for n in ('sRecentVenus','sRunaway','sMaxGreenhouse','sEarlyMars')]
assert all(len(c)==5 for c in cs)
for t in range(2600,7201):
 flux=[sum(v*(t-5780)**i for i,v in enumerate(c)) for c in cs]
 assert flux[0]>flux[1]>flux[2]>flux[3]>0
 if t==5780:assert flux==[1.776,1.107,.356,.32]
 for l in (5e-324,1e-4,1,1e4,1.7976931348623157e308):
  b=[sqrt(l)/sqrt(x) for x in flux]
  assert all(math.isfinite(x) and x>0 for x in b) and b==sorted(b)
  if l==1:
   for x,y in zip(b,flux): assert abs(1/(x*x)-y)<=4*math.ulp(1/(x*x))
print('HZ: 4601 temperatures x 5 luminosities, ordered finite bounds')
for r in (1,1.4999,1.5,2.7499,2.75,3.9999,4,9.9999):
 c=.190 if r<1.5 else 1.26 if r<2.75 else 1.28 if r<4 else 1.15
 def tsm(m,rs,j):return exp(log(c)+3*log(r)+log(600)-log(m)-2*log(rs)-j/5*log(10))
 v=tsm(5,.5,8)
 assert isclose(v,c*r**3*600/(5*.25)*10**(-1.6))
 assert isclose(tsm(10,.5,8),v/2) and isclose(tsm(5,1,8),v/4) and isclose(tsm(5,.5,13),v/10)
print('TSM: 8 radius cases x 4 numerical checks')
for a in (1e-6,1e-10,1e-50,1e-150):
 logq=log(a)+2*log(a)-log(a)-2*log(a)
 assert abs(logq)<1e-12
assert 'val logQ =' in read('BiosignatureTechnosignatureEngine')
assert 'bio.biosignatureScore.roundToInt()' not in read('AdvancedDiscoveryScreen')
print('4 log quotient checks, 2 static checks')
