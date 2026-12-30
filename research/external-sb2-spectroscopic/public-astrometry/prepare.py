"""Reconstruct the original public whole-catalogue request queries without dispatching."""
from pathlib import Path
import json,hashlib
P=Path(__file__).parent.resolve();H=lambda b:hashlib.sha256(b).hexdigest();r=(P.parent/'public-identity-qualification/PUBLIC_ALL_221_ALIAS_MAP.json').read_bytes();assert H(r)=='538431c4e7e3f8f2dac7fd791261273167203864c40a5b5a75e8fa90e6458ab0';a=json.loads(r);assert len(a)==221 and all(x['dr3']==[x['paper_dr3']] and len(x['dr2'])==1 for x in a)
astro=(P.parent.parent/'MAST_GAIA_ASTROMETRY.adql').read_text().split(' FROM dbo.gaia_source')[0]
d2=','.join(str(x)for x in sorted(r['dr2'][0]for r in a));d3=','.join(str(x)for x in sorted(r['dr3'][0]for r in a))
pred=f'dr2_source_id IN ({d2}) OR dr3_source_id IN ({d3})'
qs={'ASTRO':astro+f' FROM dbo.gaia_source WHERE source_id IN ({d3}) ORDER BY source_id','BRIDGE_COUNT':f'SELECT COUNT(*) AS n FROM dbo.dr2_neighbourhood WHERE {pred}','BRIDGE':f'SELECT dr2_source_id,dr3_source_id,angular_distance,magnitude_difference,proper_motion_propogation FROM dbo.dr2_neighbourhood WHERE {pred} ORDER BY dr2_source_id,dr3_source_id'}
plan=json.loads((P/'PLAN.json').read_bytes())
for k,v in qs.items():
 b=(v+'\n').encode();assert H(b)==plan['queries_sha256'][k];p=P/(k+'.adql')
 if p.exists():assert p.read_bytes()==b
 else:p.write_bytes(b)
print('All query digests reproduced; no provider request.')
