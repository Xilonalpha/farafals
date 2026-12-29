"""KOI-to-TESS reference hull metadata only, all 149 events, no photometry."""
import csv,collections,hashlib,io,json,math,sys,gzip
from pathlib import Path
from decimal import Decimal
from fractions import Fraction as F
p=Path(__file__).parent;rp=Path(sys.argv[1]);gp=Path(sys.argv[2]);H=lambda b:hashlib.sha256(b).hexdigest()
raw=(p/'TIMING_PLAN.json').read_bytes();assert H(raw)=='6c8fb02e6ec8e138c589a86fbaca7256cc932f02d0268d1cab025f4b7e4a0b80';plan=json.loads(raw)
assert H(rp.read_bytes())==plan['reference_alias_sha256'] and H(gp.read_bytes())==plan['reference_geometry_sha256']
def readcsv(name,sha):
 b=(p/name).read_bytes();assert H(b)==sha
 return list(csv.DictReader(io.StringIO(b.decode())))
a=readcsv('KOI_ROWS.csv',plan['prior_KOI_source_sha256']);b=readcsv('KOI_TIMING.csv',plan['timing_source_sha256'])
assert len(a)==len(b)==len(set(r['kepoi_name'] for r in b))==9564
byK=collections.defaultdict(list)
for r,s in zip(a,b,strict=True):
 for k in ('kepoi_name','kepid','koi_period','koi_time0bk','koi_duration'):assert r[k]==s[k],k
 byK[int(r['kepid'])].append(r|s)
# Every prior KOI match had an existing KIC and exact public primary TIC association.
ref={}
for line in rp.open():
 x=json.loads(line);assert x['partition']=='REFERENCE'
 ids={int(i['identifier']) for i in x['aliases'] if i['namespace']=='TIC' and i['relation']=='IDENTITY'}
 olds={int(i['identifier']) for i in x['aliases'] if i['namespace']=='KIC'}
 assert len(ids)==1;ref[next(iter(ids))]=olds
fn=p/'keplerticxmatch_20210831.csv.gz';assert H(fn.read_bytes())=='9b1848b6d8419fcdb949965be21b63a4aea9c3b86c6bb02dd477084306370733'
events=[]
with gzip.open(fn,'rt') as s:
 for r in csv.DictReader(s):
  if not r['tid']:continue
  t,k=int(r['tid']),int(r['kic'])
  if k in ref.get(t,set()):
   for ev in byK[k]:events.append((t,ev))
assert len(events)==len({r['kepoi_name'] for _,r in events})==149 and len({t for t,_ in events})==138
hulls={};n=0
for line in gp.open():
 x=json.loads(line,parse_float=Decimal)['acquisition'];n+=1
 if x['status']!='TRANSFERRED_VERIFIED':continue
 t=int(x['tic']);side=x['side'];key=(t,side);assert key not in hulls
 h=(F(x['first_BTJD']),F(x['last_BTJD']));assert h[1]>=h[0];hulls[key]=h
assert n==20000 and len(hulls)==19973
def parse(x):
 try:
  f=F(x)
  return f
 except (ValueError,TypeError,ZeroDivisionError):return None
def cnt(l,h,min_i):return max(0,math.floor(h)-max(min_i,math.ceil(l))+1)
def center_count(L,H,emin,emax,pmin,pmax,allbox):
 assert 0<pmin<=pmax and emin<=emax and L<=H
 if not allbox:
  pos=cnt((L-emax)/pmax,(H-emin)/pmin,0)
  neg=cnt((emin-H)/pmax,(emax-L)/pmin,1)
 else:
  pos=cnt((L-emin)/pmin,(H-emax)/pmax,0)
  neg=cnt((emax-H)/pmin,(emin-L)/pmax,1)
 return pos+neg
# Independently enumerate small synthetic signed-cycle examples to verify exact inequalities.
checks=0
for emin in [F(-5),F(0),F(7)]:
 for ewidth in [F(0),F(1,3)]:
  for pmin in [F(1),F(3,2)]:
   for pw in [F(0),F(1,4)]:
    for L in [F(-10),F(-2),F(2),F(10)]:
     Hh=L+F(5);emax=emin+ewidth;pmax=pmin+pw
     possible=guaranteed=0
     for i in range(-50,51):
      corners=[e+i*q for e in (emin,emax) for q in (pmin,pmax)]
      possible+=int(min(corners)<=Hh and max(corners)>=L)
      guaranteed+=int(min(corners)>=L and max(corners)<=Hh)
     assert possible==center_count(L,Hh,emin,emax,pmin,pmax,False) and guaranteed==center_count(L,Hh,emin,emax,pmin,pmax,True);checks+=1
out=collections.defaultdict(collections.Counter);err_minutes=collections.defaultdict(list)
for tic,r in events:
 d=r['koi_disposition'];c=out[d];c['events']+=1
 period,E,D=[parse(r[v]) for v in ('koi_period','koi_time0bk','koi_duration')]
 if period is None or period<=0 or E is None or D is None or D<=0:
  c['invalid_nominal_ephemeris']+=1;continue
 E-=2167;nom=[];poss=[];certain=[]
 pm,pp,em,ep=[parse(r[v]) for v in ('koi_period_err2','koi_period_err1','koi_time0bk_err2','koi_time0bk_err1')]
 validated=(None not in (pm,pp,em,ep) and pm<0<pp and em<0<ep and period+pm>0)
 for side in ('A','B'):
  h=hulls.get((tic,side))
  if h is None:c['missing_hull_'+side]+=1;nom.append(None);poss.append(None);certain.append(None);continue
  L,Hh=h;v=center_count(L,Hh,E,E,period,period,False);nom.append(v)
  c['nominal_centers_'+side]+=v;c['events_nominal_at_least_one_'+side]+=v>0
  if validated:
   low,high=E+em,E+ep;pmin,pmax=period+pm,period+pp
   po=center_count(L,Hh,low,high,pmin,pmax,False);ce=center_count(L,Hh,low,high,pmin,pmax,True)
   assert ce<=v<=po
   poss.append(po);certain.append(ce)
   c['possible_centers_'+side]+=po;c['all_box_center_hull_'+side]+=ce
   c['events_possible_at_least_one_'+side]+=po>0;c['events_all_box_at_least_one_'+side]+=ce>0
   mid=(L+Hh)/2;cy=round((mid-E)/period);width=(max(low+cy*pmin,low+cy*pmax,high+cy*pmin,high+cy*pmax)-min(low+cy*pmin,low+cy*pmax,high+cy*pmin,high+cy*pmax))*1440
   err_minutes[d].append(float(width))
  else:
   poss.append(None);certain.append(None)
 if not validated:c['invalid_or_missing_timing_errors']+=1
 for name,vals in [('nominal',nom),('possible',poss),('all_box',certain)]:
  if len(vals)==2 and None not in vals:
   c['events_'+name+'_both_hulls_evaluable']+=1;c['events_'+name+'_both_at_least_one']+=min(vals)>=1;c['events_'+name+'_both_at_least_three']+=min(vals)>=3
summ=[]
for d,c in sorted(out.items()):
 v=sorted(err_minutes[d]);summ.append({'disposition':d,'counts':dict(sorted(c.items())),'timing_box_width_minutes_at_hull_midpoint':{'min':min(v),'median':(v[(len(v)-1)//2]+v[len(v)//2])/2,'max':max(v)} if v else None})
print(json.dumps({'scope':plan['scope'],'plan_sha256':H(raw),'exact_timing_snapshot_rows':len(a),'joined_KOI_events':len(events),'joined_reference_hosts':len({t for t,_ in events}),'verified_product_hulls':len(hulls),'independent_synthetic_signed_cycle_checks':checks,'summaries':summ,'protected_access':False,'new_photometry':0,'FAP':None,'FPP':None,'NFPP':None,'certified_independent_nulls':0},sort_keys=True,indent=2,allow_nan=False))
