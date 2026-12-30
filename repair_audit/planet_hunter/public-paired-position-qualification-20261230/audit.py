"""Nominal sky-position continuity, planned-target neighbours only; no protected access."""
import collections,csv,hashlib,io,json,math,contextlib
from pathlib import Path
import numpy as np
from scipy.spatial import cKDTree
P=Path(__file__).resolve().parent;R=P.parent;H=lambda b:hashlib.sha256(b).hexdigest();raw=(P/'PLAN.json').read_bytes();plan=json.loads(raw)
for f,h in plan['sources'].items():assert H((R/f).read_bytes())==h,f
f=R/'public-late-multisector-precision/audit.py';src=f.read_text();env={'__file__':str(f)}
with contextlib.redirect_stdout(io.StringIO()):exec(compile(src[:src.index('baseline=[r for r in pairs')],str(f),'exec'),env)
pairs=env['pairs'];hosts={t for t,*_ in pairs};assert len(pairs)==14869 and len(hosts)==6406
roster=''.join(f'{t}\n'for t in sorted(hosts)).encode();rf=P/'LOCAL_COMPLETE_PUBLIC_RESOLVER_ROSTER.txt'
if rf.exists():assert rf.read_bytes()==roster
else:rf.write_bytes(roster);rf.chmod(0o600)
weak=json.loads((R/'public-paired-astronomical-qualification/LOCAL_FROZEN_WEAK_50PPM.json').read_bytes());weak=set(weak);assert len(weak)==25 and weak<=hosts
visits={ (t,*x) for t,x,y,*_ in pairs }|{ (t,*y) for t,x,y,*_ in pairs };bysec=collections.defaultdict(dict);full={};coords={}
def vec(ra,de):
 a,b=np.deg2rad([ra,de]);return np.array([np.cos(b)*np.cos(a),np.cos(b)*np.sin(a),np.sin(b)])
def ang(a,b):return float(np.rad2deg(np.arctan2(np.linalg.norm(np.cross(a,b)),np.dot(a,b)))*3600)
rad=(21,42,60);counts=collections.Counter();stats=collections.defaultdict(list);near={};deltas={}
for sec in (31,32,33,34,105,106,107,108,109):
 if sec==109:
  b=(R/'public-sector109-complete/planned.txt').read_bytes();rec=next(x for x in json.loads((R/'public-sector109-complete/ACQUISITION.json').read_bytes())['receipts']if x['label']=='planned');assert H(b)==rec['sha256']
 else:b,rec=env['safe_file']('targetlist',sec);assert b is not None
 rows=list(csv.DictReader(x for x in b.decode('utf-8-sig').splitlines()if x.strip()and not x.startswith('#')));data={}
 for r in rows:
  t=int(r['TICID']);a,d,m=map(float,(r['RA'],r['Dec'],r['Tmag']));assert math.isfinite(a+d+m)and 0<=a<360 and -90<=d<=90 and t not in data
  data[t]=(int(r['Camera']),int(r['CCD']),a,d,m)
 full[sec]=data;keys=sorted(data);u=np.array([vec(*data[t][2:4])for t in keys]);ix={t:i for i,t in enumerate(keys)};tree=cKDTree(u);n=0
 for t,s,cam,ccd in visits:
  if s!=sec:continue
  n+=1;assert t in data and data[t][:2]==(cam,ccd);i=ix[t];coords[t,s]=u[i]
  # Nearest PLANNED target in the same sector, across detector boundaries too.
  ds,js=tree.query(u[i],k=2);assert i in js; j=next(j for j in js if j!=i);sep=ang(u[i],u[j]);dm=data[keys[j]][4]-data[t][4];local=[]
  # Verify full range using direct spherical dot product; exact count of neighbours at thresholds.
  hits=tree.query_ball_point(u[i],2*math.sin(math.radians(60/3600)/2)+1e-14);hits=[j for j in hits if j!=i];seps=[ang(u[i],u[j])for j in hits];near[t,s]={'sep':sep,'dm':dm,'counts':{r:sum(z<=r for z in seps)for r in rad},'brighter_counts':{r:sum(z<=r and data[keys[j]][4]<=data[t][4]for j,z in zip(hits,seps))for r in rad}}
  assert all(near[t,s]['counts'][r]==0 if sep>r else near[t,s]['counts'][r]>=1 for r in rad)
  if t in weak:
   # Independent direct search over the entire planned list for weak cohort.
   dd=np.linalg.norm(u-u[i],axis=1);dd[i]=np.inf;jj=int(np.argmin(dd));assert abs(ang(u[i],u[jj])-sep)<1e-8
   for r in rad:assert int(np.sum(dd<=2*math.sin(math.radians(r/3600)/2)))==near[t,s]['counts'][r]
 counts['sector_rows']+=len(data);bysec[sec]={'public_rows':len(data),'exact_paired_unique_visits':n}
assert len(coords)==len(visits)==len(near)
for t,x,y,*_ in pairs:deltas[t,x[0],y[0]]=ang(coords[t,x[0]],coords[t,y[0]])
def summarize(ids):
 v=[n for (t,s),n in near.items()if t in ids];d=[n for (t,a,b),n in deltas.items()if t in ids];vv=[(t,s,n)for (t,s),n in near.items()if t in ids];return {'hosts':len(ids),'visits':len(v),'pairs':len(d),'nominal_cross_visit_coord_delta_arcsec':{'median':float(np.median(d)),'max':max(d),'zero':sum(a<1e-9 for a in d),'gt_1_arcsec':sum(a>1 for a in d),'gt_21_arcsec':sum(a>21 for a in d)},'nearest_planned_neighbor_arcsec':{'min':min(n['sep']for n in v),'median':float(np.median([n['sep']for n in v]))},'nearby_planned_visits':{r:sum(n['counts'][r]>0 for n in v)for r in rad},'nearby_planned_hosts':{r:len({t for t,s,n in vv if n['counts'][r]>0})for r in rad},'brighter_planned_visits':{r:sum(n['brighter_counts'][r]>0 for n in v)for r in rad}}
print(json.dumps({'scope':plan['scope'],'plan_sha256':H(raw),'complete_public_resolver_roster_count':len(hosts),'complete_public_resolver_roster_sha256':H(roster),'public_sector_rows':counts['sector_rows'],'sector_detail':bysec,'all':summarize(hosts),'frozen_weak_50ppm':summarize(weak),'weak_bruteforce_neighbour_parity':True,'position_reference_epoch_not_certified':True,'physical_neighborhood_incomplete':True,'protected_access':False,'photometry_downloads':0,'network_requests':0,'certified_independent_nulls':0,'FAP':None,'FPP':None,'NFPP':None},sort_keys=True,indent=2))
