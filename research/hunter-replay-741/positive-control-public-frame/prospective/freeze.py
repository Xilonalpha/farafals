"""Freeze whole positive frame before any blind comparison. No protected access."""
import ast,csv,collections,gzip,hashlib,io,json,re,sys,zipfile
from pathlib import Path
H=lambda b:hashlib.sha256(b).hexdigest()
base=Path(sys.argv[1]);here=Path(__file__).parent;root=base.parent;frame=base/'positive-control-public-frame';q=base/'public-precision-frame';priv=root/'private-overlap'
def read(p,sha):
 b=p.read_bytes();assert H(b)==sha,p;return b
planraw=(here/'PLAN.json').read_bytes();plan=json.loads(planraw)
read(frame/'PLAN.json',plan['sources']['public_capacity_plan'])
dev=json.loads(read(here/'PRIVATE_PUBLIC_DEVELOPMENT_IDENTITIES.json',plan['sources']['public_development_receipt']));assert dev['scope']=='PUBLIC_PRIOR_DEVELOPMENT_IDENTITY_ONLY' and len(dev['sources'])==48
exclude={15363900,231717326,259377017,1043473,770714}|set(map(int,dev['TIC']));ns={'KIC':set(map(int,dev['KIC'])),'EPIC':set()}
# Prior PUBLIC witness rosters entirely, not their later overlap receipts.
for f,h in [('PRIVATE_WITNESS.json','5d1a9a4067caac17039b4432ba62f38dd8216ad8e301abd1e613a2ab972a21c5'),('PRIVATE_DEVELOPMENT_EXCLUDED_WITNESS.json','d24573a81c1d301efdb23f873d72fcb98c45a4b90c7972cf0d557006eaa0e1f6')]:
 exclude|={t for _,_,t in json.loads(read(q/f,h))}
r=read(root/'private-reference-screen/reference.ndjson','88ae2b9312ac308e07f574dd671495500ee19ae8b7492670173c8e6f966e0771');ref=set()
for l in r.splitlines():
 x=json.loads(l);assert x['partition']=='REFERENCE'
 for a in x['aliases']:
  n=a['namespace'];v=int(a['identifier'])
  if n=='TIC':
   exclude.add(v)
   if a['relation']=='IDENTITY':ref.add(v)
  elif n in ns:ns[n].add(v)
assert len(ref)==10000
with zipfile.ZipFile(priv/'SINTESYS-7fbd39a-finalization-science-private-20261223.zip') as z:
 b=z.read('controls/external-control-prefilter-7fbd39a/CANDIDATES.tsv');assert H(b)=='332695fc66df62b5117633bb74723dd803c9a107467e175ee9fbacbef30cef4b';h={int(x['tic']) for x in csv.DictReader(io.StringIO(b.decode()),delimiter='\t')};assert len(h)==1285;exclude|=h
with zipfile.ZipFile(priv/'SINTESYS-9c72b78-dependence-and-new-control-frame-private.zip') as z:
 b=z.read('population/PILOT-ROSTER.json');assert H(b)=='faf1b04ea90fd94f2a0edd38888996923b3aae6dfc5152f549f096d6d4d69fe5';h={int(x['tic']) for x in json.loads(b)};assert len(h)==48;exclude|=h
exclude|={int(x['tic']) for x in json.loads(read(priv/'six-development-order-private.json','1ff48f0b549c87c8a73aaeb7bbd9300304216106c7bdafb7c0cc7878f987ace6'))}
exclude|={int(x['tic']) for x in json.loads(read(base/'ctoi-prospective-metadata/PRIVATE_FROZEN_CTOI_NATIVE_PILOT.json','4bbe29c90ace292ab1602f33b17bc7b3adf9ea87ea675bf830e1e5b89d6a55d9'))}
# Public integer alias relations only; invalid/missing rows cannot certify identity.
links=collections.defaultdict(set);rev=collections.defaultdict(set)
for n,name,h,col in [('KIC','keplerticxmatch_20210831.csv.gz','9b1848b6d8419fcdb949965be21b63a4aea9c3b86c6bb02dd477084306370733','kic'),('EPIC','k2ticxmatch_20210831.csv.gz','b45566820464f76e2f8a02be9f67088663c57c7661c5591cf41dc9fe1ce59ffc','epic')]:
 f=base/'exofop-crossmission-identity'/name
 assert H(f.read_bytes())==h
 with gzip.open(f,'rt') as s:
  for x in csv.DictReader(s):
   if not re.fullmatch(r'[1-9]\d*',x['tid'] or '') or not re.fullmatch(r'[1-9]\d*',x[col] or ''):continue
   t=int(x['tid']);a=(n,int(x[col]));links[t].add(a);rev[a].add(t)
before=len(exclude);iters=0
while True:
 prior=(len(exclude),sum(map(len,ns.values())))
 for t in list(exclude):
  for n,a in links.get(t,()):ns[n].add(a)
 for n,vals in ns.items():
  for a in vals:exclude.update(rev.get((n,a),()))
 iters+=1
 if prior==(len(exclude),sum(map(len,ns.values()))):break
exsha=H(json.dumps(sorted(exclude),separators=(',',':')).encode())
# Reuse original full PUBLIC metadata loader only, no protected membership.
src=(frame/'audit.py').read_text();assert H(src.encode())=='df99985ef160163f7e8f267cc4d6a8bba1d826420060a908e08be05bfbb2b26d'
# audit.py expects parent directory based on __file__; explicit namespace and paths.
env={'__file__':str(frame/'audit.py')};exec(compile(src[:src.index('output={')],str(frame/'audit.py'),'exec'),env)
events=env['events'];early=env['early'];late=env['late'];data=env['data']
eligible=[v for v in events if v[4] and v[3]!='<0.6' and v[0] not in exclude and v[0] in early and v[0] in late]
by=collections.defaultdict(list)
for tic,label,dep,per,_ in eligible:by[tic].append((label,dep,per))
roster=[]
for tic in sorted(by):
 aa=sorted(early[tic]);bb=sorted(late[tic]);assert aa and bb and tic not in exclude
 roster.append({'tic':tic,'events':sorted(by[tic]),'A_options':[{'detector':a,'file':data[a[0]][tic]} for a in aa],'B_options':[{'detector':b,'file':data[b[0]][tic]} for b in bb]})
assert len(roster)==len({r['tic'] for r in roster})
out=here/'PRIVATE_FROZEN_POSITIVE_FRAME.json';w=json.dumps(roster,sort_keys=True,separators=(',',':')).encode()
if out.exists():assert out.read_bytes()==w
else:out.write_bytes(w);out.chmod(0o600)
pe=env['calc'](eligible)
result={'scope':'FROZEN_POSITIVE_FRAME_PENDING_BLIND_CHECK','plan_sha256':H(planraw),'all_known_development_exclusion_TIC_count_before_alias_closure':before,'all_known_development_exclusion_TIC_count_after_alias_closure':len(exclude),'exclusion_digest':exsha,'alias_closure_iterations':iters,'frozen_frame_hosts':len(roster),'frozen_event_declarations':len(eligible),'frozen_frame_sha256':H(w),'provisional_geometric_capacity':pe,'by_depth':{d0:env['calc']([v for v in eligible if v[2]==d0]) for d0 in ['<50','50-<80','80-<120','120-<300','300-<800','>=800']},'protected_roster_access':False,'photometry_downloads':0,'scientific_eligible_hosts':0,'cohort_selected_for_execution':False,'FAP':None}
print(json.dumps(result,sort_keys=True,indent=2))
