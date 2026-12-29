"""Nominal transit-window overlap only; no actual cadence occupancy or statistical null."""
import collections as C, contextlib, csv, hashlib, io, json, math, pathlib, runpy, sys, zipfile
P=pathlib.Path;here=P(__file__).parent;H=lambda b:hashlib.sha256(b).hexdigest()
plan=json.loads((here/'PLAN.json').read_text());parent=here.parent/'reference-cross-section-dependence/audit.py'
assert H(parent.read_bytes())==plan['reference_audit_sha256']
argv=sys.argv[:]
assert len(argv)==4
try:
 sys.argv=[str(parent),*argv[1:]]
 with contextlib.redirect_stdout(io.StringIO()):prev=runpy.run_path(str(parent))
finally:sys.argv=argv
keys={t:g for t,g,v in prev['rows']};geo=prev['geometry'];assert len(keys)==9978
def tab(b):return list(csv.DictReader(io.StringIO(b.decode()),delimiter='\t'))
fitted={};missing=C.Counter()
def number(s):
 try:
  x=float(s);return x if math.isfinite(x) else None
 except (TypeError,ValueError):return None
with zipfile.ZipFile(argv[1]) as z:
 m={}
 for line in z.read('SHA256SUMS.txt').decode().splitlines():
  h,n=line.split(maxsplit=1);n=n.lstrip('*').removeprefix('./');assert n not in m;m[n]=h
 def read(n):
  b=z.read(n);assert H(b)==m[n];return b
 for n in sorted(n for n in m if n.startswith('processing/replay-') and n.endswith('/A-frozen.tsv')):
  a=tab(read(n));b={r['tic']:r for r in tab(read(n.replace('A-frozen.tsv','B-fixed.tsv')))}
  for x in a:
   t=x['tic'];y=b[t]
   assert t in keys and t not in fitted
   fitted[t]={}
   for side,p,e,d,s,h in [('A',x['fitP'],x['fitT0'],x['fitHours'],x['startA'],x['endA']),('B',y['BblindP'],y['BblindEpoch'],y['BblindHours'],x['startB'],x['endB'])]:
    vals=[number(v) for v in (p,e,d,s,h)]
    if None in vals:missing[side,'fit_or_hull_missing']+=1;continue
    p,e,d,s,h=vals
    if p==e==d==0:
     state=x['stateA'] if side=='A' else y['BblindState']
     assert state in ('NO_SIGNIFICANT_TRANSIT','SINGLE_EVENT_ONLY')
     missing[side,'no_fitted_periodic_clock_'+state]+=1;continue
    d/=24
    if not (p>0 and 0<d<p and h>s):missing[side,'invalid_geometry']+=1;continue
    gg=geo[t,side]
    lo=max(s,gg['first_BTJD']);hi=min(h,gg['last_BTJD'])
    if hi<=lo:missing[side,'no_intersecting_hull']+=1;continue
    windows=[]
    for k in range(math.floor((lo-e-d/2)/p),math.ceil((hi-e+d/2)/p)+1):
     c=e+k*p;l=max(lo,c-d/2);r=min(hi,c+d/2)
     if l<r:windows.append((l,r))
    assert all(windows[i][1]<=windows[i+1][0] for i in range(len(windows)-1))
    fitted[t][side]=(lo,hi,d/p,windows)
assert len(fitted)==9978
def sweep(rows):
 # observed nominal sum choose(active,2) and independent phase benchmark
 # with weights d/P, conditioned on fixed hulls. Integrate both by endpoint sweep.
 ev=[]
 for lo,hi,duty,windows in rows:
  ev.extend([(lo,0,duty),(hi,0,-duty)])
  for a,b in windows:ev.extend([(a,1,1),(b,1,-1)])
 ev.sort();last=ev[0][0];active=0;curr=0.;square=0.;obs=[];ref=[];maxactive=0
 for x,kind,delta in ev:
  dt=x-last;assert dt>=0
  if dt>0:
   obs.append(dt*active*(active-1)/2);ref.append(dt*(curr*curr-square)/2)
   maxactive=max(maxactive,active)
  if kind:active+=delta
  else:curr+=delta;square+=math.copysign(delta*delta,delta)
  last=x
 assert active==0 and abs(curr)<1e-8 and abs(square)<1e-8
 return math.fsum(obs),math.fsum(ref),maxactive
def direct(rows):
 obs=[];ref=[]
 for i,(l,h,d,ww) in enumerate(rows):
  for L,H,D,WW in rows[:i]:
   ref.append(max(0,min(h,H)-max(l,L))*d*D)
   j=k=0
   while j<len(ww) and k<len(WW):
    a,b=ww[j];c,e=WW[k];obs.append(max(0,min(b,e)-max(a,c)))
    if b<e:j+=1
    else:k+=1
 return math.fsum(obs),math.fsum(ref)
def group(s,detector):
 g=C.defaultdict(list)
 for t,v in fitted.items():
  if s not in v:continue
  key=keys[t][0 if s=='A' else 1]
  g[key if detector else key[:1]].append(v[s])
 vals=[];verified=0;maxerr=0
 for k,rows in sorted(g.items()):
  o,r,m=sweep(rows)
  if len(rows)>=2 and verified<2:
   od,rd=direct(rows);assert math.isclose(o,od,rel_tol=1e-9,abs_tol=1e-8) and math.isclose(r,rd,rel_tol=1e-9,abs_tol=1e-8)
   maxerr=max(maxerr,abs(o-od),abs(r-rd));verified+=1
  vals.append((len(rows),o,r,m))
 obs=math.fsum(x[1] for x in vals);ref=math.fsum(x[2] for x in vals)
 return dict(groups=len(vals),host_fit_count=sum(x[0] for x in vals),sum_nominal_pair_overlap_days=obs,ideal_uniform_phase_pair_overlap_days=ref,descriptive_ratio=obs/ref if ref>0 else None,groups_observed_above_reference=sum(x[1]>x[2]+1e-8 for x in vals),max_simultaneous_nominal_windows=max(x[3] for x in vals),direct_verified_groups=verified,direct_max_abs_error_days=maxerr)
out=dict(scope=plan['scope'],plan_sha256=H((here/'PLAN.json').read_bytes()),reference_pairs=len(fitted),actual_timestamp_flags_available=False,full_cadence_masks_available=False,results={s:{'fits':sum(s in x for x in fitted.values()),'missing':{q:n for (side,q),n in missing.items() if side==s},'nominal_windows':sum(len(v[s][3]) for v in fitted.values() if s in v),'sector':group(s,False),'detector':group(s,True)} for s in ('A','B')},protected_access=False,new_photometry=0,certified_nulls=0,FAP=None,FPP=None,NFPP=None)
print(json.dumps(out,indent=2,sort_keys=True,allow_nan=False))
