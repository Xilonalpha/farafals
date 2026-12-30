"""Public literature context for previously frozen unprotected public frame.
No protected membership check, no individual identifiers in aggregate output."""
import csv,collections as C,hashlib,json,math,pathlib,re,sqlite3
P=pathlib.Path(__file__).parent;R=P.parent/'external-halo-tess-2026';H=lambda b:hashlib.sha256(b).hexdigest();plan=json.loads((P/'PLAN.json').read_bytes())
def gitblob(b):return hashlib.sha1(f'blob {len(b)}\0'.encode()+b).hexdigest()
def load(n):
 p=P/n;v=p.read_bytes();assert gitblob(v)==plan['source_git_blobs'][n];return list(csv.DictReader(v.decode().splitlines())),H(v)
arc,arcsha=load('ARC.csv');hpic,hpicsha=load('HPIC.csv');assert len(arc)==len(hpic)==12944
def unique_name(rows):
 a={r['star_name']:r for r in rows};assert len(a)==len(rows);return a
aa=unique_name(arc);hh=unique_name(hpic);assert aa.keys()==hh.keys()
def idnum(s):return int(s) if re.fullmatch(r'[0-9]+',s)and int(s)>0 else None
def finite(s):
 try:
  x=float(s);return x if math.isfinite(x)else None
 except (TypeError,ValueError):return None
def read_expected(path,digest):
 b=path.read_bytes();assert H(b)==digest;return b
raw=read_expected(R/'public-frame-restoration/LOCAL_COMPLETE_PUBLIC_RESOLVER_ROSTER.txt',plan['frozen_public_frame_sha256'])
roster={int(s)for s in raw.decode().splitlines()};assert len(roster)==6406
alias=json.loads(read_expected(R/'public-frame-restoration/LOCAL_PUBLIC_COMPLETE_ALIAS_MAP.json',plan['frozen_public_alias_sha256']));amap={int(x['tic']):[int(s)for s in x['dr3']]for x in alias};assert set(amap)==roster
weak=set(json.loads(read_expected(R/'SINTESYS-private-50ppm-frozen-roster.json',plan['frozen_weak_roster_sha256'])));assert len(weak)==25 and weak<=roster
bytic=C.defaultdict(list);bygaia=C.defaultdict(list)
coords=C.Counter()
for name,r in hh.items():
 x=aa[name];assert int(x['TSS_tier'])==int(r['TSS_tier'])
 if (finite(x['ra']),finite(x['dec']))==(finite(r['ra']),finite(r['dec'])):coords['exact_numeric_coordinate_match']+=1
 else:coords['coordinate_conflict']+=1
 t=idnum(r['TIC _id']);g=idnum(r['gaia_dr3_id'])
 if t is not None:bytic[t].append(name)
 if g is not None:bygaia[g].append(name)
assert coords['coordinate_conflict']==0
# Independently audit join cardinalities using SQLite full exact INTEGER precision.
db=sqlite3.connect(':memory:');db.execute('create table hip(tic integer,gaia integer,name text primary key)');db.executemany('insert into hip values(?,?,?)',[(idnum(r['TIC _id']),idnum(r['gaia_dr3_id']),n)for n,r in hh.items()]);db.execute('create table frame(tic integer primary key,gaia integer,weak integer)');db.executemany('insert into frame values(?,?,?)',[(t,amap[t][0]if len(amap[t])==1 else None,int(t in weak))for t in roster])
fields={'rotation':'prot_adopt','photometric_jitter':'phot_jitter_adopt','vsini':'vsini_adopt','s_index':'S_index_adopt','log_RHK':'RHK_adopt','activity_cycle':'act_cycle_adopt'}
provenance={'rotation':'r_prot_adopt','photometric_jitter':'r_phot_jitter','vsini':'r_vsini_adopt','s_index':'r_S_index_adopt','log_RHK':'r_RHK_adopt','activity_cycle':'r_act_cycle'}
db.execute('create index hip_tic on hip(tic)');db.execute('create index hip_gaia on hip(gaia)');db.execute('create index frame_gaia on frame(gaia)')
def summary(roster,weak_only):
 out=C.Counter();measure=C.Counter();sources={f:C.Counter()for f in fields};jitter=[];rot=[]
 for t in sorted(roster):
  ns=bytic[t]
  if not ns:
   out['TIC_no_match']+=1
   if len(amap[t])==1 and len(bygaia[amap[t][0]])==1:out['Gaia_only_unique_no_exact_TIC']+=1
   continue
  if len(ns)!=1:out['TIC_ambiguous']+=1;continue
  out['TIC_unique']+=1;n=ns[0];r=hh[n];v=aa[n];g=idnum(r['gaia_dr3_id'])
  if g is not None and len(bygaia[g])>1:out['HPIC_DR3_nonunique']+=1
  if g is None:out['HPIC_DR3_missing']+=1;continue
  if len(amap[t])!=1:out['public_DR3_missing_or_ambiguous']+=1;continue
  if amap[t][0]!=g:out['DR3_mismatch']+=1;continue
  if len(bygaia[g])!=1:continue
  out['TIC_DR3_agree_unique']+=1
  any_m=False
  for f,col in fields.items():
   val=finite(v[col]);src=v[provenance[f]]
   if val is not None:
    assert src not in ('','nan','NaN')
    measure[f]+=1;sources[f][src]+=1;any_m=True
    if f=='photometric_jitter':jitter.append(val)
    if f=='rotation':rot.append(val)
  if any_m:out['at_least_one_literature_measurement']+=1
 clause='where f.weak=1'if weak_only else ''
 q=db.execute(f'select count(*) from frame f join (select tic from hip where tic is not null group by tic having count(*)=1) h on h.tic=f.tic {clause}').fetchone()[0];assert q==out['TIC_unique']
 q=db.execute(f'select count(*) from frame f join hip h on h.tic=f.tic and h.gaia=f.gaia join (select tic from hip where tic is not null group by tic having count(*)=1) u on u.tic=h.tic join (select gaia from hip where gaia is not null group by gaia having count(*)=1) v on v.gaia=h.gaia {clause}').fetchone()[0];assert q==out['TIC_DR3_agree_unique']
 def stats(v):
  if not v:return None
  s=sorted(v);n=len(s);return {'n':n,'min':s[0],'median':(s[(n-1)//2]+s[n//2])/2,'max':s[-1]}
 return {'frame_n':len(roster),'identity_counts':dict(out),'literature_available_counts':dict(measure),'measurement_source_counts':{f:dict(v)for f,v in sources.items()},'photometric_jitter_ppm_context_only':stats(jitter),'rotation_days_context_only':stats(rot),'SQLite_exact_integer_join_parity':True,'certified_nulls':0}
print(json.dumps({'plan_sha256':H((P/'PLAN.json').read_bytes()),'source_sha256':{'ARC':arcsha,'HPIC':hpicsha},'source_git_blob_verified':True,'reference_name_and_coordinate_join':dict(coords),'HPIC_positive_TIC_ids':sum(len(v)for v in bytic.values()),'HPIC_unique_TIC_keys':len(bytic),'HPIC_positive_DR3_ids':sum(len(v)for v in bygaia.values()),'HPIC_unique_DR3_keys':len(bygaia),'full_public_frame':summary(roster,False),'frozen_weak_25':summary(weak,True),'protected_access':False,'FAP':None,'FPP':None,'NFPP':None,'scope':'Literature context; no astrophysical independence or signal absence established.'},sort_keys=True,indent=2))
