import csv,collections as C,hashlib,json,pathlib,re,sqlite3
P=pathlib.Path(__file__).parent;R=P.parent.parent/'external-halo-tess-2026';H=lambda b:hashlib.sha256(b).hexdigest();plan=json.loads((P/'PLAN.json').read_bytes())
def read(p,d):
 b=p.read_bytes();assert H(b)==d;return b
roster=set(map(int,read(R/'public-frame-restoration/LOCAL_COMPLETE_PUBLIC_RESOLVER_ROSTER.txt',plan['public_roster_sha256']).decode().splitlines()));assert len(roster)==6406
alias=json.loads(read(R/'public-frame-restoration/LOCAL_PUBLIC_COMPLETE_ALIAS_MAP.json',plan['public_alias_map_sha256']));assert set(x['tic']for x in alias)==roster
h=list(csv.DictReader(read(P.parent/'HPIC.csv',plan['public_HPIC_sha256']).decode().splitlines()))
weak=set(json.loads(read(R/'SINTESYS-private-50ppm-frozen-roster.json',plan['frozen_weak_roster_sha256'])));assert len(weak)==25 and weak<=roster
def ident(x):return int(x)if re.fullmatch(r'[0-9]+',x)and int(x)>0 else None
ht=C.defaultdict(list);hg=C.defaultdict(list)
for r in h:
 t=ident(r['TIC _id']);g=ident(r['gaia_dr3_id'])
 if t is not None:ht[t].append((t,g))
 if g is not None:hg[g].append((t,g))
out=[];counts=C.Counter();weak_counts=C.Counter();sets={k:C.defaultdict(set)for k in ('tic','dr2','dr3')}
for a in sorted(alias,key=lambda a:a['tic']):
 t=a['tic'];old2=set(map(int,a['dr2']));old3=set(map(int,a['dr3']));new3=set();possible_tics={t};loc=C.Counter()
 if len(ht[t])==1:
  _,g=ht[t][0]
  if g is not None and len(hg[g])==1:
   new3.add(g)
   if not old3:loc['supplemental_HPIC_DR3_without_original']+=1
   elif g not in old3:loc['contrary_HPIC_DR3_candidate']+=1
   else:loc['HPIC_DR3_concordant']+=1
 for g in old3:
  if len(hg[g])==1:
   alt,_=hg[g][0]
   if alt is not None and alt!=t:
    possible_tics.add(alt);loc['possible_alternate_TIC_same_DR3']+=1
 loc['old_DR2_missing']+=int(not old2);loc['old_DR3_missing']+=int(not old3);loc['union_DR3_missing']+=int(not(old3|new3))
 o={'tic':t,'tic_candidates':sorted(possible_tics),'original_dr2':sorted(old2),'original_dr3':sorted(old3),'HPIC_supplemental_DR3_candidates':sorted(new3),'status':'NOMINAL_SCREEN_ONLY_NOT_CERTIFIED'}
 out.append(o)
 for k,ls in [('tic',possible_tics),('dr2',old2),('dr3',old3|new3)]:
  for i in ls:sets[k][i].add(t)
 counts.update(loc)
 if t in weak:weak_counts.update(loc)
# Verify full union exact key counts/duplicate groups via SQLite without exposing identifiers.
db=sqlite3.connect(':memory:');db.execute('create table aliases(k text,v integer,owner integer,primary key(k,v,owner))')
db.executemany('insert into aliases values(?,?,?)',[(k,v,t)for k,m in sets.items()for v,owners in m.items()for t in owners])
unions={}
for k,m in sets.items():
 dup=sum(len(ts)>1 for ts in m.values())
 q=db.execute('select count(*) from (select v from aliases where k=? group by v having count(*)>1)',(k,)).fetchone()[0];assert q==dup
 unions[k]={'distinct_candidate_ids':len(m),'shared_between_frame_targets':dup,'targets_in_shared_groups':len(set().union(*(s for s in m.values()if len(s)>1)))if dup else 0}
# Local only, deterministic and no identifier output.
raw=json.dumps(out,separators=(',',':'),sort_keys=True).encode()+b'\n';(P/'LOCAL_FROZEN_NOMINAL_UNION.json').write_bytes(raw)
print(json.dumps({'plan_sha256':H((P/'PLAN.json').read_bytes()),'frame_size':len(out),'weak_size':25,'frozen_union_sha256':H(raw),'full_frame_counts':dict(counts),'weak_frame_counts':dict(weak_counts),'candidate_union_counts':unions,'SQLite_parity':True,'protected_access':False,'blind_overlap_executed':False,'cohort_released':False,'FAP':None,'FPP':None,'NFPP':None},sort_keys=True,indent=2))
