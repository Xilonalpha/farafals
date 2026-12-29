"""Public ExoFOP immutable snapshots; private reference join, aggregate-only output."""
import collections,csv,gzip,hashlib,json,re,sys
from pathlib import Path
p=Path(__file__).parent;src=Path(sys.argv[1])
H=lambda b:hashlib.sha256(b).hexdigest()
raw=(p/'PLAN.json').read_bytes();assert H(raw)=='cdeeefc0d0526496efa50e7b41a1a6cc8664c2d613658219d1ee08a2f84c2049'
plan=json.loads(raw);assert H(src.read_bytes())==plan['reference_sha256']
def num(s):
 assert isinstance(s,str) and re.fullmatch('[1-9][0-9]*',s), 'malformed decimal identity'
 return int(s)
ref=[]; allTICs=set()
for line in src.open():
 r=json.loads(line);assert r['partition']=='REFERENCE'
 ids={num(a['identifier']) for a in r['aliases'] if a['namespace']=='TIC' and a['relation']=='IDENTITY'}
 maybe={num(a['identifier']) for a in r['aliases'] if a['namespace']=='TIC' and a['relation']=='POSSIBLE'}
 old={num(a['identifier']) for a in r['aliases'] if a['namespace']=='KIC'}
 oldE={num(a['identifier']) for a in r['aliases'] if a['namespace']=='EPIC'}
 assert len(ids)==1
 ref.append((next(iter(ids)),maybe,old,oldE));allTICs.update(ids|maybe)
assert len(ref)==len(set(r[0] for r in ref))==10000
result=[]; private_matches=collections.defaultdict(list);links_by_namespace={}
for spec,col in zip(plan['sources'],['kic','epic']):
 file=p/Path(spec['url']).name;assert H(file.read_bytes())==spec['sha256']
 direct=collections.defaultdict(list);reverse=collections.defaultdict(set);global_tic=collections.Counter();global_notes=collections.Counter();missing=0;n=0
 with gzip.open(file,'rt',encoding='utf-8',newline='') as f:
  rd=csv.DictReader(f);assert rd.fieldnames[0:2]==['tid',col]
  for row in rd:
   n+=1;oid=num(row[col]);t=row['tid'];assert oid not in reverse, 'duplicate external identity in catalog'
   note=row['notes'];global_notes[note]+=1
   reverse[oid]=set()
   if not t:missing+=1;continue
   tid=num(t);reverse[oid].add(tid);global_tic[tid]+=1
   if tid in allTICs:direct[tid].append((oid,note))
 assert n==spec['expected_rows']==len(reverse)
 c=collections.Counter(); candidate_owners=collections.defaultdict(set);methods=collections.Counter()
 for tid,maybe,oldK,oldE in ref:
  old=oldK if col=='kic' else oldE
  dm=direct[tid]; am=[a for alias in maybe for a in direct[alias]]
  dset={a[0] for a in dm};aset={a[0] for a in am};joined=dset|aset
  c['direct_primary_targets']+=bool(dset);c['possible_alias_targets']+=bool(aset);c['any_targets']+=bool(joined)
  c['alias_only_targets']+=bool(aset and not dset);c['candidate_multiple_external_ids']+=len(joined)>1
  c['new_target_alias_namespace']+=bool(joined and not old);c['existing_alias_targets']+=bool(old)
  c['existing_confirmed_by_exact_public_tic_link']+=bool(old&joined)
  c['existing_alias_no_public_result']+=bool(old and not joined)
  c['existing_alias_disagreement']+=bool(old and joined and not old&joined)
  c['existing_alias_additional_candidates']+=bool(old and joined-old)
  c['existing_alias_reverse_mapped_to_other_tic']+=bool(any(reverse.get(o,set())-({tid}|maybe) for o in old))
  for oid,note in set(dm+am):
   methods[note]+=1;candidate_owners[oid].add(tid)
  for oid in old:candidate_owners[oid].add(tid)
  for oid in joined: private_matches[tid].append((col,oid,oid in dset,oid in aset))
 c['distinct_candidate_external_ids_joined']=len({o for tid in private_matches for ns,o,*_ in private_matches[tid] if ns==col})
 c['cross_reference_external_ids_shared_including_existing']=sum(len(s)>1 for s in candidate_owners.values())
 c['cross_reference_distinct_owner_pair_count_including_existing']=len({tuple(sorted((a,b))) for s in candidate_owners.values() for a in s for b in s if a<b})
 links_by_namespace[col]={'targets_any':{tid for tid,_,_,_ in ref if any(v[0]==col for v in private_matches[tid])}}
 result.append({'namespace':col.upper(),'source_sha256':spec['sha256'],'source_rows':n,'source_missing_TIC':missing,'source_distinct_nonempty_TIC':len(global_tic),'source_TIC_multiple_external_ids':sum(v>1 for v in global_tic.values()),'source_max_external_ids_per_TIC':max(global_tic.values()),'source_notes':dict(sorted(global_notes.items())),'reference_join':dict(sorted(c.items())),'reference_join_notes':dict(sorted(methods.items()))})
# A private manifest can be built later by the trustee; this output has never included identities.
out={'scope':plan['scope'],'plan_sha256':H(raw),'reference_rows':len(ref),'public_catalogue_results':result,'reference_any_crossmission_target':len(links_by_namespace['kic']['targets_any']|links_by_namespace['epic']['targets_any']),'reference_both_crossmission_targets':len(links_by_namespace['kic']['targets_any']&links_by_namespace['epic']['targets_any']),'protected_access':False,'new_photometry':0,'external_private_ID_requests':0,'new_certified_independent_nulls':0,'FAP':None,'FPP':None,'NFPP':None}
print(json.dumps(out,sort_keys=True,indent=2,allow_nan=False))
