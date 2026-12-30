"""Local public astronomical qualification with frozen provenance. No protected read or new network."""
import collections,csv,hashlib,io,json,re,sqlite3,sys,contextlib
from pathlib import Path
from decimal import Decimal as D
P=Path(__file__).resolve().parent;R=P.parent;H=lambda b:hashlib.sha256(b).hexdigest();raw=(P/'PLAN.json').read_bytes();plan=json.loads(raw)
assert H(raw)=='ab72416204ba1a845b511a92f88459f58fef9b27332aef86a070c9bd72bf8b08'
for x,h in plan['source_hashes'].items():assert H((R/x).read_bytes())==h,x
# Reconstruct prior verified PUBLIC pair roster without rerunning geometry or detector optimizers.
f=R/'public-late-multisector-precision/audit.py';src=f.read_text();env={'__file__':str(f)}
with contextlib.redirect_stdout(io.StringIO()):exec(compile(src[:src.index('baseline=[r for r in pairs')],str(f),'exec'),env)
pairs=env['pairs'];assert len(pairs)==14869 and len({t for t,*_ in pairs})==6406
strata={'all_hosts':{t for t,*_ in pairs}}
for dep in (50,80,120,300,800):strata[str(dep)+'ppm']={t for t,x,y,A,B in pairs if A[1] is not None and B[1] is not None and (D('7.1')*A[1])**2<=D(dep**2*14) and (D('7.1')*B[1])**2<=D(dep**2*14)}
assert [len(strata[str(d)+'ppm']) for d in (50,80,120,300,800)]==[25,148,547,2933,4502]
# Freeze deterministic full weak frame BEFORE labels; never replace any member.
weak=(json.dumps(sorted(strata['50ppm']),separators=(',',':'))+'\n').encode();wf=P/'LOCAL_FROZEN_WEAK_50PPM.json'
if wf.exists():assert wf.read_bytes()==weak
else:wf.write_bytes(weak);wf.chmod(0o600)
# Existing exact development-exclusion prefix is reused, including source-hash validation.
f=R/'positive-control-public-frame/prospective/freeze.py';src=f.read_text();env2={'__file__':str(f)};orig=sys.argv;sys.argv=[str(f),str(R)]
try:exec(compile(src[:src.index('# Reuse original full PUBLIC metadata loader')],str(f),'exec'),env2)
finally:sys.argv=orig
exclude=env2['exclude'];links=env2['links'];assert len(exclude)>=12897
# Public nominal alias maps (not astrometric certification).
records=collections.defaultdict(list)
for path,srcname in [(R/'public-sector-gaia-source/PUBLIC_S99_S100_NOMINAL_GAIA_MAP.json','S99S100'),(R/'external-sb2-spectroscopic/public-identity-qualification/PUBLIC_ALL_221_ALIAS_MAP.json','SB2')]:
 for r in json.loads(path.read_bytes()):
  t=r.get('requested_tic',r.get('tic'));resolved=r.get('resolved_tic',r.get('resolved'));assert isinstance(t,int)
  records[t].append((srcname,resolved,{k:tuple(r[k])for k in ('dr2','dr3','kic','epic')}))
flags=collections.defaultdict(set);labels=collections.defaultdict(set)
paths={'confirmed_transiting_ps':'positive-control-public-frame/prospective/orbital-labels/rows.csv','tois':'ctoi-prospective-metadata/tois.csv','ctois':'ctoi-prospective-metadata/ctois.csv','eb':'kepler-tess-eb-public/TESS_EB.csv'}
counts={}
for k,f in paths.items():
 data=list(csv.DictReader((R/f).read_text().splitlines()));key={'confirmed_transiting_ps':'tic_id','tois':'TIC ID','ctois':'TIC ID','eb':'tess_id'}[k];missing=0
 for row in data:
  v=row[key].strip()
  if not v:missing+=1;continue
  m=re.fullmatch(r'(?:TIC )?([1-9][0-9]*)',v);assert m;t=int(m[1]);flags[k].add(t)
  labels[k,{'confirmed_transiting_ps':'CONFIRMED_TRANSITING','tois':row.get('TFOPWG Disposition',''),'ctois':row.get('User Disposition',''),'eb':'CATALOGUED_EB'}[k]].add(t)
 counts[k]={'rows':len(data),'missing':missing,'unique_hosts':len(flags[k])}
# Public SB2 source labels independently of photometry.
for l in (R/'external-sb2-spectroscopic/table2.txt').read_text().splitlines():
 if len(l)>=401 and re.fullmatch(r'\s*\d+',l[:9]):flags['spectroscopic_SB2'].add(int(l[:9]))
assert len(flags['spectroscopic_SB2'])==221
# Public Kepler labels via retained historical KIC links; nominal associations, not same-source proof.
kois=collections.defaultdict(set)
for r in csv.DictReader((R/'exofop-crossmission-identity/KOI_ROWS.csv').read_text().splitlines()):kois[int(r['kepid'])].add(r['koi_disposition'])
for t in strata['all_hosts']:
 for ns,a in links.get(t,()):
  if ns=='KIC':
   for lab in kois.get(a,()):labels['nominal_KIC_KOI',lab].add(t);flags['nominal_KIC_KOI'].add(t)
union=set.union(*flags.values());out={}
# Compute alias conflicts globally on the public maps, not just selected targets.
reverse=collections.defaultdict(set)
for t,rows in records.items():
 for _,_,a in rows:
  for k in ('dr2','dr3'):
   for v in a[k]:reverse[k,v].add(t)
qualified=set();mapped=set();mismatch=set();multiple=set();shared=set()
for t,rows in records.items():
 mapped.add(t);d={k:set(v for _,_,a in rows for v in a[k])for k in ('dr2','dr3')}
 if any(rs!=[t] for _,rs,_ in rows):mismatch.add(t)
 if any(len(d[k])!=1 for k in d):multiple.add(t)
 if any(len(reverse[k,v])>1 for k in d for v in d[k]):shared.add(t)
 if t not in mismatch|multiple|shared:qualified.add(t)
# Independent SQL counts for all strata.
with sqlite3.connect(':memory:')as db:
 db.executescript('create table f(s text,t integer,primary key(s,t));create table c(k text,t integer,primary key(k,t));create table d(t integer primary key);create table q(t integer primary key);');db.executemany('insert into f values (?,?)',[(k,t)for k,vs in strata.items()for t in vs]);db.executemany('insert into c values (?,?)',[(k,t)for k,vs in flags.items()for t in vs]);db.executemany('insert into d values (?)',[(t,)for t in exclude]);db.executemany('insert into q values (?)',[(t,)for t in qualified]);
 for k,ids in strata.items():
  fresh=ids-exclude;res={'hosts':len(ids),'known_development_overlap':len(ids&exclude),'remaining_not_known_development':len(fresh),'public_nominal_alias_map_covered':len(ids&mapped),'unique_DR2_DR3_nominal':len(ids&qualified),'fresh_unique_DR2_DR3_nominal':len(fresh&qualified),'catalogue_flags':{a:len(ids&ts)for a,ts in sorted(flags.items())},'raw_labels':{a+'/'+b:len(ids&ts)for(a,b),ts in sorted(labels.items())},'any_catalogue_flag':len(ids&union),'no_flag_in_retained_catalogues':len(ids-union),'fresh_no_flag_and_unique_nominal_alias':len((fresh-union)&qualified),'fresh_flagged_and_unique_nominal_alias':len(fresh&union&qualified),'physical_independence_certified':0,'scientific_eligible_hosts':0}
  assert db.execute('select count(*) from f join d using(t) where s=?',(k,)).fetchone()[0]==res['known_development_overlap'];assert db.execute('select count(*) from f join q using(t) where s=?',(k,)).fetchone()[0]==res['unique_DR2_DR3_nominal'];assert db.execute('select count(distinct t) from f join c using(t) where s=?',(k,)).fetchone()[0]==res['any_catalogue_flag'];out[k]=res
print(json.dumps({'scope':plan['scope'],'plan_sha256':H(raw),'weak_frame_sha256':H(weak),'weak_frame_frozen_before_catalogue_review':True,'public_pair_rows':len(pairs),'known_development_exclusion_count':len(exclude),'known_development_exclusion_digest':env2['exsha'],'catalogue_sources':counts,'strata':out,'independent_SQLite_count_parity':True,'physical_astrometry_and_aperture_separation_unverified':True,'catalogue_absence_not_null':True,'protected_access':False,'photometry_downloads':0,'network_requests':0,'certified_independent_nulls':0,'FAP':None,'FPP':None,'NFPP':None},sort_keys=True,indent=2))
