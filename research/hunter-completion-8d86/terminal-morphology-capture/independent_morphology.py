"""Reconstruct original fixed-clock morphology from archived prepared rows independently.
No new provider access. Reused route instances are not independent observations."""
import collections, hashlib, json, math, struct, pathlib, sys
def sha(p):return hashlib.sha256(pathlib.Path(p).read_bytes()).hexdigest()
class Reader:
 def __init__(self,p):self.f=open(p,'rb')
 def read(self,s):return struct.unpack('>'+s,self.f.read(struct.calcsize('>'+s)))
 def i(self):return self.read('i')[0]
 def q(self):return self.read('q')[0]
 def d(self):return self.read('d')[0]
 def b(self):return self.read('?')[0]
 def utf(self):n=self.read('H')[0];return self.f.read(n)
 def end(self):assert self.f.read()==b''
def cases(first,second):
 r=Reader(first);assert r.i()==0x47574231 and r.i()==28918
 rows=[r.read('ddd') for i in range(28918)]
 assert r.i()==66
 for j in range(66):
  p,t,h,depth=r.read('dddd');yield rows,p,t,h
  for a in range(4):
   assert r.i()==a*25;n=r.i();r.i()
   for i in range(n):r.read('qidd?')
 r.end()
 r=Reader(second);assert r.i()==0x44474331
 sets=[]
 for j in range(r.i()):
  r.q();assert r.i() in [1,2]
  sets.append([r.read('ddddd')[:3] for _ in range(r.i())])
 assert len(sets)==4 and r.i()==12
 for j in range(12):
  rows=sets[r.i()];r.i();r.b();p,t,h,depth=r.read('dddd');r.utf();r.read('iii');yield rows,p,t,h
 r.end()
def seqsum(xs):
 z=0.0
 for x in xs:z+=x
 return z
def avg(xs):return seqsum(xs)/len(xs)
def bits(x):return None if x is None else str(struct.unpack('>q',struct.pack('>d',x))[0])
def calc(rows,p,t,h):
 half=h/(48*p)
 ordered=sorted({x[0]:x for x in reversed(rows) if math.isfinite(x[0]) and math.isfinite(x[1])}.values())
 a={};b={};outside=[]
 for x in ordered:
  c=(x[0]-t)/p;k=math.floor(c+.5);j=math.floor(c);phase=c-k;sec=c-j-.5
  if -half<=phase<half:a.setdefault(k,[]).append(x)
  elif -half<=sec<half:b.setdefault(j,[]).append(x)
  else:outside.append(x)
 assert len(outside)>=10
 baseline=avg([r[1] for r in outside]);ref=1+baseline
 variance=seqsum((x[1]-baseline)*(x[1]-baseline) for x in outside)/(len(outside)-1)
 gaps=sorted(y[0]-x[0] for x,y in zip(ordered,ordered[1:]));cadence=gaps[len(gaps)//2]
 cross=power=0.;pairs=0
 for x,y in zip(outside,outside[1:]):
  if y[0]-x[0]>1.5*cadence:continue
  u=x[1]-baseline;v=y[1]-baseline
  cross+=2*u*v;power+=u*u+v*v;pairs+=1
 rho=max(0.,min(.9,cross/power)) if power>0 else 0.
 inflation=(1+rho)/(1-rho)
 def mv(rows):return seqsum(max(variance,(r[2]*r[2] if math.isfinite(r[2]) and r[2]>0 else 0.)) for r in rows)*inflation/len(rows)/len(rows)
 def group(gs):
  gs=list(gs);events=[x for x in gs if len(x)>=2]
  out=dict(groups=len(gs),rows=sum(map(len,gs)),eligibleEvents=len(events),eligibleRows=sum(map(len,events)))
  if len(events)<2:return dict(out,averageBits=None,scatterBits=None,propagatedBits=None,dropBits=None,error2Bits=None,estimable=False),None
  means=[avg([x[1] for x in rs]) for rs in events]
  m=avg(means);scatter=seqsum((x-m)*(x-m) for x in means)/(len(events)-1)/len(events)
  propagated=seqsum(mv(rs) for rs in events)/len(events)/len(events)
  drop=baseline-m;error2=max(scatter,propagated)
  valid=math.isfinite(m) and math.isfinite(error2) and error2>0
  return dict(out,averageBits=bits(m),scatterBits=bits(scatter),propagatedBits=bits(propagated),dropBits=bits(drop),error2Bits=bits(error2),estimable=valid),(drop,error2) if valid else None
 og,o=group([v for k,v in a.items() if k%2]);eg,e=group([v for k,v in a.items() if not k%2]);sg,s=group(b.values())
 def ppm(f):
  if f is None:return None
  q=max(0,f[0])/ref*1e6
  return q if math.isfinite(q) and q<1e6 else None
 od,ed,sd=map(ppm,[o,e,s])
 oe=abs(o[0]-e[0])/math.sqrt(o[1]+e[1]) if o is not None and e is not None and od is not None and ed is not None else None
 omv=mv(outside) if sd is not None else None
 snr=max(0.,s[0])/math.sqrt(s[1]+omv) if sd is not None else None
 serr=math.sqrt(s[1]+omv)/ref*1e6 if sd is not None else None
 if serr is not None and (not math.isfinite(serr) or serr<=0):serr=None
 veto=oe is not None and math.isfinite(oe) and 0<=oe<=3 and snr is not None and math.isfinite(snr) and snr<3
 return dict(scope='ACTUAL_MORPHOLOGY_OPERANDS_NOT_FAP',status='PARTITION_AND_ESTIMATES_RETURNED',calibrationEligible=False,
  inputRows=len(rows),orderedRows=len(ordered),primaryRows=sum(map(len,a.values())),secondaryRows=sum(map(len,b.values())),outsideRows=len(outside),
  baselineBits=bits(baseline),referenceBits=bits(ref),varianceBits=bits(variance),cadenceBits=bits(cadence),crossBits=bits(cross),powerBits=bits(power),
  adjacentPairs=pairs,rhoBits=bits(rho),inflationBits=bits(inflation),outsideMeanVarianceBits=bits(omv),odd=og,even=eg,secondary=sg,
  oddDepthPpmBits=bits(od),evenDepthPpmBits=bits(ed),oddEvenSigmaDiffBits=bits(oe),secondaryDepthPpmBits=bits(sd),secondarySnrBits=bits(snr),secondaryErrorPpmBits=bits(serr),vetoPass=veto)
def compare(a,b,path,errors):
 if isinstance(a,dict):
  assert a.keys()==b.keys()
  for k in a:compare(a[k],b[k],path+'.'+k,errors)
 elif a!=b:errors.append((path,a,b))
if __name__=='__main__':
 first,second,ledger=sys.argv[1:]
 observed=[json.loads(line) for line in open(ledger)]
 errors=[];n=0
 for j,(rows,p,t,h) in enumerate(cases(first,second)):
  reconstructed=calc(rows,p,t,h);compare(reconstructed,observed[j],str(j),errors);n+=1
 assert n==len(observed)==78
 report={'scope':'ARCHIVED_COUNTERFACTUAL_NOT_INDEPENDENT_NOT_FAP','records':n,'firstInputSha256':sha(first),'secondInputSha256':sha(second),'kotlinLedgerSha256':sha(ledger),'rawFieldDifferences':len(errors)}
 print(json.dumps(report,sort_keys=True))
 if errors:
  print('FIRST_DISCREPANCIES',errors[:10],file=sys.stderr)
  raise SystemExit(1)
