"""Frozen publicly derived witness, no protected roster read. Aggregate only."""
import collections,csv,gzip,hashlib,json,sys
from pathlib import Path
p=Path(__file__).parent;rp=Path(sys.argv[1]);H=lambda b:hashlib.sha256(b).hexdigest()
raw=(p/'WITNESS_METADATA_PLAN.json').read_bytes();assert H(raw)=='4048db379383a38e8b819c54ca47423d5ea14bf3479d38354267a47186f1718c';plan=json.loads(raw);w=(p/'PRIVATE_WITNESS.json').read_bytes();assert H(w)==plan['witness_sha256'] and H(rp.read_bytes())==plan['reference_sha256']
rows=json.loads(w);ids={t for _,_,t in rows};assert len(rows)==len(ids)==756
ref_primary=set();ref_possible=set();ref_ids={'KIC':set(),'EPIC':set()}
for l in rp.open():
 r=json.loads(l);assert r['partition']=='REFERENCE'
 for a in r['aliases']:
  ns=a['namespace'];v=int(a['identifier'])
  if ns=='TIC':
   (ref_primary if a['relation']=='IDENTITY' else ref_possible).add(v)
  elif ns in ref_ids:ref_ids[ns].add(v)
assert len(ref_primary)==10000
maps={};stats=[]
for ns,name,sha,col in [('KIC','keplerticxmatch_20210831.csv.gz','9b1848b6d8419fcdb949965be21b63a4aea9c3b86c6bb02dd477084306370733','kic'),('EPIC','k2ticxmatch_20210831.csv.gz','b45566820464f76e2f8a02be9f67088663c57c7661c5591cf41dc9fe1ce59ffc','epic')]:
 f=p.parent/'exofop-crossmission-identity'/name;assert H(f.read_bytes())==sha
 m=collections.defaultdict(set)
 with gzip.open(f,'rt') as s:
  for row in csv.DictReader(s):
   if row['tid'] and int(row['tid']) in ids:m[int(row['tid'])].add(int(row[col]))
 maps[ns]=m
 stats.append({'namespace':ns,'witness_candidate_targets':len(m),'witness_multiple_candidate_external_ids':sum(len(v)>1 for v in m.values()),'external_candidate_ids':len(set().union(*m.values())) if m else 0,'witness_targets_linked_to_existing_reference_external_alias':sum(bool(v&ref_ids[ns]) for v in m.values())})
# Preserve local-only identity metadata for possible blind trustee, not selection revision.
priv=[{'tic':t,'detector_a':a,'detector_b':b,'KIC_candidates':sorted(maps['KIC'].get(t,[])),'EPIC_candidates':sorted(maps['EPIC'].get(t,[])),'GAIA_complete':False} for a,b,t in rows]
valid=json.dumps(priv,sort_keys=True,separators=(',',':')).encode();out=p/'PRIVATE_WITNESS_ALIASES.json';out.write_bytes(valid);out.chmod(0o600)
print(json.dumps({'scope':plan['scope'],'plan_sha256':H(raw),'witness_entries':len(ids),'exact_prior_reference_TIC_overlap':len(ids&ref_primary),'prior_reference_possible_TIC_alias_overlap':len(ids&ref_possible),'public_crossmission_alias_stats':stats,'local_private_alias_map_sha256':H(valid),'witness_unchanged':True,'protected_access':False,'new_photometry':0,'external_private_ID_requests':0,'certified_independent_nulls':0,'FAP':None,'FPP':None,'NFPP':None},sort_keys=True,indent=2))
