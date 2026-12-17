"""Offline cross-checks, independent Python calculations, not a Kotlin execution."""
from pathlib import Path
from math import *
import json,re,os,subprocess,sys
os.chdir(Path(__file__).resolve().parent)
def src(name):return next(Path('../../app/src/main').rglob(name+'.kt')).read_text()
def sample(k):return json.load(open(k+'.json'))['sample']
r=src('PureTicCatalogRepository')
blocks=re.findall(r'PureTicCandidate\(\s+ticId = "(\d+)",(.*?)\n        \)',r,re.S)
assert len(blocks)==8
for tid,b in blocks:
 key=re.search(r'candidateKey = "(.+?)"',b)[1]
 row,=[o for o in sample('details') if str(o['tid'])==tid and key==tid+'_TOI_'+o['toi']]
 assert 'NASA TOI • '+row['tfopwg_disp'] in b
 for k,col in zip('apparentMag estimatedPeriodDays transitDurationHours transitDepthPpm stellarTeffK stellarRadiusSun distancePc raDeg decDeg'.split(),'st_tmag pl_orbper pl_trandurh pl_trandep st_teff st_rad st_dist ra dec'.split()):
  assert float(re.search(k+r' = ([^,]+)',b)[1])==row[col],(tid,k)
print('8 TOI identities, dispositions and 72 fields agree with NASA extract')
a=src('AstrometryEngine')
coord=re.findall(r'LocalTicCoordinateEntry\("(\d+)", "[^"]+", ([-.\d]+), ([-.\d]+), .*?isExternallyVerified = true',a)
assert len(coord)==17 and len(set(t for t,_,_ in coord))==17
eps=radians(float(re.search('J2000_OBLIQUITY_DEG = ([.0-9]+)',a)[1]))
for tid,ra,dec in coord:
 if tid in ("141913165","167418703"):
  ex=json.load(open("../lot102/"+tid+".json"))
  assert ex["basic_info"]["tic_id"]==tid and all(float(ex["coordinates"][k])==float(v) for k,v in [("ra",ra),("dec",dec)])
 else: assert any(str(x.get('tid',x.get('tic_id',''))).replace('TIC ','')==tid and x['ra']==float(ra) and x['dec']==float(dec) for k in ('details','other','toc') for x in sample(k))
 u,v=map(lambda x:radians(float(x)),(ra,dec))
 x,y,z=cos(v)*cos(u),cos(v)*sin(u),sin(v)
 l=atan2(y*cos(eps)+z*sin(eps),x)
 b=asin(z*cos(eps)-y*sin(eps))
 assert abs(asin(sin(b)*cos(eps)+cos(b)*sin(eps)*sin(l))-v)<1e-12
 assert abs(remainder(atan2(sin(l)*cos(eps)*cos(b)-sin(b)*sin(eps),cos(l)*cos(b))-u,2*pi))<1e-12
print('17 coordinates agree, ecliptic round trips within 1e-12 radians')
s=src('AstrophysicsConstants')
def c(k):return float(re.search(r'const val '+k+r' = ([e0-9._+-]+)',s)[1])
au=c('AU_M');R=c('R_SUN_M')/au;T=c('T_SUN_EFF_K')
axis=exp((log(c('GM_SUN_NOMINAL'))+2*(log(365.256)+log(86400)-log(2*pi)))/3-log(au))
teq=exp(log(T)+0.5*log(R/2)+0.25*log1p(-0.3))
earth=(c('R_EARTH_EQ_M')/c('R_SUN_M'))**2*1e6
assert abs(axis-1)<1e-5 and abs(teq-254.6)<0.2 and 84<earth<84.1
for d in sample('details'):
 r,t=d['st_rad'],d['st_teff']
 lum=exp(2*log(r)+4*(log(t)-log(T)))
 assert isclose(lum,4*pi*(r*c('R_SUN_M'))**2*c('SIGMA_SB')*t**4/3.828e26,rel_tol=0.001)
for w in (3e-7,5e-7,1e-6,1e-5):
 h,c0,k=c('H_SI'),c('C_SI'),c('K_B_SI')
 q=h*c0/(w*k*T)
 assert isclose(exp(log(2*h*c0*c0)-5*log(w)-log(expm1(q))),2*h*c0*c0/(w**5*expm1(q)),rel_tol=1e-12)
print('Solar benchmarks (AU, K, ppm):',axis,teq,earth,'12 luminosities, 4 Planck checks')
assert len(sample('gaia_join')['data'][0])==10
assert json.load(open('gaia_star.json'))['status']=='400'
subprocess.run([sys.executable,'curve.py'],check=True)
