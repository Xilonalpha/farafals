"""Private deterministic pre-blind frame. No protected files read."""
from pathlib import Path
import collections as C,contextlib,hashlib,io,json,os,runpy,sys
here=Path(__file__).parent;base=here.parent
H=lambda b:hashlib.sha256(b).hexdigest()
raw=(here/'FREEZE_PLAN.json').read_bytes();plan=json.loads(raw)
audit=here/'audit.py';assert H(audit.read_bytes())==plan['prior_dr25_audit_sha256']
with contextlib.redirect_stdout(io.StringIO()):data=runpy.run_path(str(audit))
geo=data['geo'];direct=data['direct'];st=data['st'];tce=data['tce'];nominal=data['nominal'];valid=data['valid']
hosts=[]
for t in data['allhosts']:
 k=int(direct[t]['kic']);r=st.get(k)
 if r is not None and not tce[k] and int(r['ntce'])==int(r['nkoi'])==int(r['nconfp'])==0 and valid(r) and all(nominal(r,h) for h in data['durations']):
  hosts.append((t,k))
assert len(hosts)==1216
# Execute ONLY the pre-blind development/reference exclusion prefix from the exact previous code.
prev=base/'positive-control-public-frame/prospective/freeze.py';b=prev.read_bytes();assert H(b)==plan['prior_development_prefix_source_sha256']
env={'__file__':str(prev)};argv=sys.argv[:]
try:
 sys.argv=[str(prev),str(base.resolve())]
 exec(compile(b.decode().split('# Reuse original full PUBLIC metadata loader only, no protected membership.')[0],str(prev),'exec'),env)
finally:sys.argv=argv
excluded=set(env['exclude']);ns={k:set(v) for k,v in env['ns'].items()}
pos=prev.parent/'PRIVATE_FROZEN_POSITIVE_FRAME.json';b=pos.read_bytes();assert H(b)==plan['whole_original_positive_preblind_sha256']
positive={int(r['tic']) for r in json.loads(b)};assert len(positive)==825
before=len(excluded);excluded|=positive
links,rev=env['links'],env['rev']
while True:
 old=len(excluded),sum(map(len,ns.values()))
 for t in list(excluded):
  for n,a in links.get(t,()):ns[n].add(a)
 for n,vals in ns.items():
  for a in vals:excluded.update(rev.get((n,a),()))
 if old==(len(excluded),sum(map(len,ns.values()))):break
survivors=[(t,k) for t,k in sorted(hosts) if t not in excluded and k not in ns['KIC']]
roster=[dict(tic=t,kic=k,A_options=sorted(v for v in geo[t] if v[0]<=54),B_options=sorted(v for v in geo[t] if v[0]>=55)) for t,k in survivors]
assert all(x['A_options'] and x['B_options'] for x in roster)
assert len({x['tic'] for x in roster})==len({x['kic'] for x in roster})==len(roster)
payload=(json.dumps(roster,sort_keys=True,separators=(',',':'))+'\n').encode()
p=here/'PRIVATE_PREBLIND_KEPLER_FRAME.json'
if p.exists():assert p.read_bytes()==payload
else:
 fd=os.open(p,os.O_WRONLY|os.O_CREAT|os.O_EXCL,0o600)
 with os.fdopen(fd,'wb') as f:f.write(payload);f.flush();os.fsync(f.fileno())
result=dict(scope=plan['scope'],plan_sha256=H(raw),nominal_historical_eligible_metadata=1216,previous_exclusion_count=before,additional_positive_original_count=len(positive),final_exclusion_count=len(excluded),excluded_from_1216=len(hosts)-len(roster),frozen_hosts=len(roster),frozen_sha256=H(payload),frozen_bytes=len(payload),protected_access=False,protected_check_performed=False,photometry_downloads=0,actual_null_certified=0,release_for_individual_data=False,FAP=None)
print(json.dumps(result,indent=2,sort_keys=True))
