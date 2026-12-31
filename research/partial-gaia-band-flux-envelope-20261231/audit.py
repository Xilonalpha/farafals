import json,pathlib,math,hashlib,collections,decimal
P=pathlib.Path(__file__).parent; B=P.parent
H=lambda b:hashlib.sha256(b).hexdigest()
plan=json.loads((P/'PLAN.json').read_bytes());pair={}
for i,sha in enumerate(plan['input_sha256'],1):
 b=(B/f'page{i:02}.json').read_bytes();assert H(b)==sha
 for r in json.loads(b)['data']:
  k=(r['query_ordinal'],r['MatchID']);assert type(k[1]) is int and 0<k[1]<2**63
  if k in pair:assert r==pair[k]
  pair[k]=r
assert len(pair)==1908
bindings=json.loads((B/'LOCAL_CENTER_BINDINGS.json').read_bytes())
selfs={x['query_ordinal']:pair[(x['query_ordinal'],int(x['dr3']))] for x in bindings if x['dr3'] is not None and (x['query_ordinal'],int(x['dr3'])) in pair}
assert len(selfs)==15
def pos(v):return isinstance(v,(int,float)) and math.isfinite(v) and v>0
result={'input_pairs':1908,'self_sources':15,'paired_flux':{},'bands':{},'different_band_classification':{},'complete_cones':0,'physical_contamination_exclusions':0,'FAP':None}
D=lambda x:decimal.Decimal(str(x))
for band in ['g','rp']:
 key=f'phot_{band}_mean_flux'
 eligible=[(n,g,r,selfs[n]) for (n,g),r in pair.items() if n in selfs and g!=selfs[n]['MatchID'] and pos(r[key]) and pos(selfs[n][key])]
 result['paired_flux'][band]={'neighbors':len(eligible),'hosts':len({n for n,_,_,_ in eligible})}
 rows={}
 for ppm in plan['depths_ppm']:
  d=ppm*1e-6
  threshold=d/(1-d)
  possible=[];near=[];less=[]
  for n,g,r,s in eligible:
   ratio=r[key]/s[key];a=threshold/ratio
   # independent equivalent inequality, exact decimal parsing of original JSON numeric strings
   ds=D(ppm)/D(1000000); dec_ok=(D(r[key])*(1-ds)>=D(s[key])*ds)
   assert dec_ok==(a<=1)
   if a<=1:possible.append((n,g));near.append(r['distanceArcMin']*60)
   if a<=.01:less.append(n)
  rows[str(ppm)]={'neighbors_conditional_throughput_ratio_le_1':len(possible),'hosts_with_such_neighbors':len({n for n,g in possible}),'neighbors_conditional_ratio_le_0_01':len(less),'hosts_ratio_le_0_01':len(set(less)),'separation_arcsec_range':[min(near),max(near)] if near else None}
 result['bands'][band]=rows
for ppm in plan['depths_ppm']:
 t=ppm*1e-6/(1-ppm*1e-6);counts=collections.Counter()
 for (n,g),r in pair.items():
  if n not in selfs or g==selfs[n]['MatchID']:continue
  s=selfs[n]
  if all(pos(q[f'phot_{k}_mean_flux']) for q in (r,s) for k in ('g','rp')):
   gg=r['phot_g_mean_flux']/s['phot_g_mean_flux']>=t;rr=r['phot_rp_mean_flux']/s['phot_rp_mean_flux']>=t
   counts[f'G_{gg}_RP_{rr}']+=1
 result['different_band_classification'][str(ppm)]=dict(counts)
print(json.dumps(result,sort_keys=True,indent=2,allow_nan=False))
