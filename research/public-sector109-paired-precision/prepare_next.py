from pathlib import Path
import contextlib,io,importlib.util,json,hashlib,gzip,re,collections
P=Path(__file__).parent;R=P.parent/'public-precision-frame';S=P.parent/'public-sector109-complete';H=lambda b:hashlib.sha256(b).hexdigest();raw=(P/'NEXT_PLAN.json').read_bytes()
spec=importlib.util.spec_from_file_location('public_sector109_audit',S/'audit.py');a=importlib.util.module_from_spec(spec)
with contextlib.redirect_stdout(io.StringIO()):spec.loader.exec_module(a)
rec=json.loads((R/'NATIVE_FRAME_ACQUISITION.json').read_bytes());assert rec['requested']==rec['verified']==100
pat=re.compile(r'tess\d{13}-s(\d{4})-(\d{16})-\d{4}-s_lc\.fits');allsets=collections.defaultdict(set)
for q in rec['all_receipts']:
 b=(R/'native-index-raw'/q['name']).read_bytes();assert H(b)==q['sha256'] and len(b)==q['bytes'] and hashlib.sha1(f'blob {len(b)}\0'.encode()+b).hexdigest()==q['expected_git_sha']
 for line in gzip.decompress(b).decode('ascii').splitlines():
  m=pat.fullmatch(line);assert m;s,t=map(int,m.groups())
  if 1<=s<=54 and t in a.base:assert t not in allsets[s];allsets[s].add(t)
receipts=json.loads((R/'ACQUISITION.json').read_text())
attempted={r['sector']for r in receipts['results']if r['provider']=='cdpp'and r['status']!='DEFERRED_PROVIDER_STOP'}
for d in (R/'raw',R/'fallback'):
 for p in d.glob('cdpp-S*.json'):
  r=json.loads(p.read_bytes())
  if r.get('status')!='DEFERRED_PROVIDER_STOP':attempted.add(r['sector'])
plan=json.loads((R/'PLAN.json').read_bytes());urls={r['sector']:r['cdpp_url']for r in plan['entries']}
chosen=sorted([s for s in range(1,55)if s not in attempted and allsets[s]],key=lambda s:(-len(allsets[s]),s))[:4]
out={'scope':json.loads(raw)['scope'],'policy_sha256':H(raw),'all_sectors_common_counts':{s:len(allsets[s])for s in range(1,55)},'already_attempted_excluded':sorted(attempted&set(range(1,55))),'chosen_order':[{'sector':s,'public_common_hosts':len(allsets[s]),'url':urls[s]}for s in chosen],'protected_access':False,'candidate_selection':False,'science_result_used':False}
print(json.dumps(out,sort_keys=True,indent=2))
