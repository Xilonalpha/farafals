#!/usr/bin/env python3
from pathlib import Path
import csv,gzip,hashlib,json,collections,itertools,contextlib,io,runpy
d=Path(__file__).resolve().parent
sha=lambda b:hashlib.sha256(b).hexdigest()
plan=json.loads((d/'ALIAS_PLAN.json').read_text())
assert sha((d/'PLAN.json').read_bytes())==plan['geometry_plan_sha256']
# Reuse the exact public geometry computation; never inspect private identities.
with contextlib.redirect_stdout(io.StringIO()):
    g=runpy.run_path(str(d/'audit.py'))
stars=set(g['stars']); near=g['pairmins']; bins=g['bins']
base=d.parent.parent/'exofop-crossmission-identity'
xmap=collections.defaultdict(set); reverse=collections.defaultdict(set); raw={}
for kind,filename in [('kic','keplerticxmatch_20210831.csv.gz'),('epic','k2ticxmatch_20210831.csv.gz')]:
    p=base/filename;assert sha(p.read_bytes())==plan['public_xmatch_sha256'][filename]
    rows=0; invalid=0
    with gzip.open(p,'rt') as f:
        for x in csv.DictReader(f):
            rows+=1
            try:t=int(x['tid']); a=(kind,int(x[kind]))
            except (TypeError,ValueError):invalid+=1;continue
            if t>0 and a[1]>0:
                xmap[t].add(a);reverse[a].add(t)
            else:invalid+=1
    raw[kind]={'total':rows,'missing_or_invalid_id':invalid}
shared_pair=set(); global_reverse_conflicts=set(); shared_alias=set()
for tic in stars:
    for a in xmap[tic]:
        if len(reverse[a])>1:global_reverse_conflicts.add(tic)
        inside=reverse[a]&stars
        if len(inside)>1:
            shared_alias.add(a)
            for x,y in itertools.combinations(sorted(inside),2):shared_pair.add((x,y))
counts={str(b):sum(k in shared_pair and dist<=b for k,dist in near.items()) for b in bins}
r={'public_host_total':len(stars),'public_xmatch_rows':raw,'host_with_any_kic_epic':sum(bool(xmap[t]) for t in stars),'host_with_multiple_distinct_aliases_in_one_namespace':sum(any(sum(a[0]==k for a in xmap[t])>1 for k in ('kic','epic')) for t in stars),'host_with_reverse_conflicting_tic_mapping':len(global_reverse_conflicts),'shared_aliases_within_public_host_union':len(shared_alias),'distinct_host_pairs_sharing_public_alias':len(shared_pair),'shared_alias_pairs_within_position_bins':counts,'exact_coincident_different_tic_pairs_sharing_public_alias':sum(k in shared_pair and dist==0 for k,dist in near.items()),'identity_or_independence_certifications':0,'protected_access':False,'scope':'2021 public aliases and geometry; no physical identity, independence or contamination certification.'}
print(json.dumps(r,sort_keys=True,indent=2))
