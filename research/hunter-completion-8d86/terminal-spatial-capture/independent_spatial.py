"""Independent numerical audit of two archived reference-epoch cone subsets, not a worker or FAP."""
import json,sys,math,hashlib,struct
from pathlib import Path
src,receipt=sys.argv[1:]
def unbits(x):return None if x is None else struct.unpack('>d',struct.pack('>q',int(x)))[0]
def eq(a,b,tol=0.0):
 if a is None or b is None:return a is b
 if math.isnan(a) or math.isnan(b):return math.isnan(a) and math.isnan(b)
 return math.isclose(a,b,abs_tol=tol,rel_tol=1e-14)
lines=iter(Path(src).read_text().splitlines());results=[]
for rec in map(json.loads,Path(receipt).read_text().splitlines()):
 header=next(lines).split('\t');_,case,ra,dec,n=header;ra,dec=float(ra),float(dec);n=int(n)
 assert rec['case']==case and rec['inputRows']==n
 raw=[]
 for _ in range(n):
  sid,x,y,g,ruwe,plx=next(lines).split('\t');x,y=float(x),float(y)
  v1=(math.cos(math.radians(dec))*math.cos(math.radians(ra)),math.cos(math.radians(dec))*math.sin(math.radians(ra)),math.sin(math.radians(dec)))
  v2=(math.cos(math.radians(y))*math.cos(math.radians(x)),math.cos(math.radians(y))*math.sin(math.radians(x)),math.sin(math.radians(y)))
  cross=(v1[1]*v2[2]-v1[2]*v2[1],v1[2]*v2[0]-v1[0]*v2[2],v1[0]*v2[1]-v1[1]*v2[0])
  sep=math.degrees(math.atan2(math.sqrt(sum(z*z for z in cross)),sum(a*b for a,b in zip(v1,v2))))*3600
  opt=lambda z:None if z=='UNKNOWN' else float(z)
  if sep<=60.0:raw.append((sid,x,y,opt(g),opt(ruwe),opt(plx),sep))
 raw.sort(key=lambda t:t[-1]);e=rec['evidence'];actual=e['rows']
 assert len(raw)==len(actual)
 assert {r[0] for r in raw}=={r['sourceId'] for r in actual}
 assert e['rosterSha256']==hashlib.sha256(b''.join(struct.pack('>q',int(s)) for s in sorted([x[0] for x in raw],key=int))).hexdigest()
 close=[r for r in raw if r[-1]<=6.0];target=close[0] if len(close)==1 else None
 targetg=(target[3] if target is not None else None)
 assert e['targetSourceId']==(target[0] if target else None)
 assert eq(unbits(e['targetGBits']),targetg)
 lookup={r['sourceId']:r for r in actual}
 inside=[];maxsep=0.0
 for sid,x,y,g,ruwe,plx,sep in raw:
  r=lookup[sid];assert r['release']=='DR3'
  assert eq(unbits(r['raBits']),x) and eq(unbits(r['decBits']),y)
  dx=x-ra
  if dx>180:dx-=360
  if dx< -180:dx+=360
  assert eq(unbits(r['deltaRaBits']),dx*math.cos(math.radians(dec))*3600,1e-10)
  assert eq(unbits(r['deltaDecBits']),(y-dec)*3600,1e-10)
  maxsep=max(maxsep,abs(unbits(r['separationBits'])-sep));assert maxsep<=1e-7
  assert eq(unbits(r['gMagBits']),float('nan') if g is None else g)
  assert eq(unbits(r['ruweBits']),ruwe) and eq(unbits(r['parallaxBits']),plx)
  is_target=target is not None and sid==target[0];assert r['isTarget']==is_target
  dg=g-targetg if g is not None and targetg is not None else float('nan')
  fr=1.0 if is_target else math.pow(10.,-.4*dg) if math.isfinite(dg) else float('nan')
  assert eq(unbits(r['deltaGBits']),dg) and eq(unbits(r['fluxRatioBits']),fr)
  if not is_target and sep<=42.:inside.append(fr)
 ratio=sum(inside) if raw and targetg is not None and all(math.isfinite(z) and z>=0 for z in inside) else float('nan')
 assert eq(unbits(e['crowdingRatioBits']),ratio,1e-14)
 results.append({'case':case,'inputConeRows':n,'within60Arcsec':len(raw),'within42ArcsecNonTarget':len(inside),
     'closeCandidates':len(close),'proxyGaiaGRatioNotTess':ratio if math.isfinite(ratio) else None,'maxSeparationDifferenceArcsec':maxsep,
     'status':e['crowdingStatus'],'unresolvedRealContamination':True})
assert next(lines,None) is None
print(json.dumps({'scope':'ARCHIVED_REFERENCE_EPOCH_CONDITIONAL_PROXY_NOT_WORKER_NOT_FAP','cases':results,
 'preparedSha256':hashlib.sha256(Path(src).read_bytes()).hexdigest(),'ledgerSha256':hashlib.sha256(Path(receipt).read_bytes()).hexdigest(),'protectedAccess':False,'newQueries':0},sort_keys=True,allow_nan=False))
