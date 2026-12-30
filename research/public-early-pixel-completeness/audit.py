"""Public native early target-pixel index closure, no actual FITS or protected access."""
import contextlib,io,importlib.util,json,hashlib,collections,re,sqlite3
from pathlib import Path
from fractions import Fraction as F
P=Path(__file__).parent;R=P.parent/'public-late-multisector-precision';H=lambda b:hashlib.sha256(b).hexdigest();raw=(P/'PLAN.json').read_bytes();plan=json.loads(raw)
assert H((R/'RESULT.json').read_bytes())=='814a9ae6d0b1242d80246fafd3640c3da0f1af30e56e7dc5b9e6603980a4d597'
assert H((R/'EXACT_RESULT.json').read_bytes())=='0b6f637b8bc6bfeb836dccd0c82b3e1511970f9e96151776d9f668096ecc0c37'
# Actual prior public audit executes once in memory; no provider request or protected access.
spec=importlib.util.spec_from_file_location('public_late_precision',R/'audit.py');a=importlib.util.module_from_spec(spec)
with contextlib.redirect_stdout(io.StringIO()):spec.loader.exec_module(a)
acq=json.loads((P/'ACQUISITION.json').read_bytes());assert H(raw)==acq['plan_sha256']
prior=json.loads((R/'RESULT.json').read_text());exact_prior=json.loads((R/'EXACT_RESULT.json').read_text())
native={};details=[]
for q in acq['receipts']:
 if q['status']!='DOWNLOADED':continue
 sec=q['sector'];b=(P/f'S{sec}-TP.txt').read_bytes();assert H(b)==q['sha256']
 tp,n=a.parse_native(b,sec,'tp');native[sec]=tp
 matches={t for t,name in a.early[sec].items()if t in tp and tp[t]=={name.removesuffix('_lc.fits')}}
 diff={t for t in a.early[sec]if t in tp and t not in matches}
 details.append({'sector':sec,'whole_public_TP_rows':n,'whole_public_TP_hosts':len(tp),'ambiguous_TP_hosts':sum(len(v)!=1 for v in tp.values()),'prior_early_LC_common_hosts':len(a.early[sec]),'same_revision_early_LC_TP':len(matches),'early_LC_with_conflicting_TP_revision':len(diff),'early_LC_no_TP_in_index':len(a.early[sec].keys()-tp.keys())})
kept=[];missing=[];unverified=[];conflict=[]
for r in a.pairs:
 t,x,y,*_=r;s=x[0]
 if s not in native:unverified.append(r);continue
 files=native[s].get(t)
 if files is None:missing.append(r);continue
 if files!={a.early[s][t].removesuffix('_lc.fits')}:conflict.append(r);continue
 kept.append(r)
assert len(kept)+len(missing)+len(unverified)+len(conflict)==len(a.pairs)==14869
# Independent SQL exact joins at pair level (all local public data; never export identities).
db=sqlite3.connect(':memory:');db.executescript('create table e(t integer,s integer,stem text,primary key(t,s));create table tp(t integer,s integer,stem text,primary key(t,s,stem));create table q(t integer,s integer,l integer,primary key(t,s,l));')
db.executemany('insert into e values(?,?,?)',[(t,s,name.removesuffix('_lc.fits'))for s,m in a.early.items()for t,name in m.items()]);db.executemany('insert into tp values(?,?,?)',[(t,s,v)for s,m in native.items()for t,vs in m.items()for v in vs]);db.executemany('insert into q values(?,?,?)',[(t,x[0],y[0])for t,x,y,*_ in a.pairs])
v=db.execute('''select q.t,q.s,q.l from q join e using(t,s) join tp using(t,s,stem) where (select count(*) from tp where tp.t=q.t and tp.s=q.s)=1''')
assert set(v)=={(t,x[0],y[0])for t,x,y,*_ in kept}
same=len(kept)==len(a.pairs);out={}
for dur in a.fields:
 for dep in (50,80,120,300,800):
  key=f'{dur}h_{dep}ppm';qq=[]
  for t,x,y,A,B in kept:
   n=A[dur];m=B[dur]
   if n is not None and m is not None and max((F(71,10)*F(n))**2,(F(71,10)*F(m))**2)<=F(dep**2*14):qq.append((t,x,y,A,B))
  old=prior['design'][key]['all_joined']
  if same:
   assert len(qq)==old['pairs']
   result=old.copy()
   if key in exact_prior['cases']:result['exact_joint_detector_TIC_max']=exact_prior['cases'][key]['exact_max']
   else:
    assert old['exact_max_with_distinct_TIC']
    result['exact_joint_detector_TIC_max']=old['detector_max']
   result['inherited_exact_proof_on_identical_pair_set']=True
  else:
   result=a.capacity(qq);result['inherited_exact_proof_on_identical_pair_set']=False
   if result.get('exact_max_with_distinct_TIC'):result['exact_joint_detector_TIC_max']=result['detector_max']
  out[key]=result
res={'scope':plan['scope'],'plan_sha256':H(raw),'sectors':details,'prior_pairs':len(a.pairs),'both_sides_exact_LC_TP_planned_CDPP_pairs':len(kept),'both_sides_distinct_hosts':len({r[0]for r in kept}),'missing_early_TP_pairs':len(missing),'conflicting_early_TP_revision_pairs':len(conflict),'unverified_early_sectors_pairs':len(unverified),'prior_pair_set_identical':same,'all_pair_geometry':prior['all_paired_geometry']if same else a.capacity(kept),'design':out,'independent_SQLite_exact_parity':True,'actual_FITS_bytes_verified':False,'photometry_downloads':0,'protected_access':False,'certified_independent_nulls':0,'FAP':None,'FPP':None,'NFPP':None}
print(json.dumps(res,sort_keys=True,indent=2))
