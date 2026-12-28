"""Rebuild the frozen public 231717326 fixture. Original repo TCE JSON is reused.
No protected registry, no target reselection, no unpinned provider bytes."""
import pathlib,sys,subprocess,hashlib,json,re,shutil
if not __debug__: raise RuntimeError('Assertions required')
source=pathlib.Path(__file__).with_name('public-known-tce-inputs.json'); dst=pathlib.Path(sys.argv[1]);dst.mkdir(exist_ok=False)
H=lambda b:hashlib.sha256(b).hexdigest(); manifest=json.loads(source.read_text());assert manifest['tic']==231717326 and not manifest['protected_access'] and manifest['independent_null_units']==0 and manifest['campaign']=='INDEX_ROSTER'
repo=source.resolve().parents[2]; ledger=[]
for row in manifest['source_rows']:
 n=row['name']; assert re.fullmatch(r'[A-Za-z0-9._-]+',n) and n not in ('.','..')
 if row['uri'] is None:continue
 out=dst/n;url=row['uri'];
 if n=='list.json' or re.fullmatch(r's\d{4}-s\d{4}-tce\d+\.json',n):
  b=(repo/'app/src/test/resources/hunter/tic231717326'/n).read_bytes();out.write_bytes(b);http='ARCHIVED_REPO_BYTES'
 else:
  x=subprocess.run(['curl','--fail','--silent','--show-error','--proto','=https','--proto-redir','=https','--location','--max-redirs','2','--max-time','60','--max-filesize',str(row['bytes']+1024),'-o',str(out),'-w','%{http_code}',url],capture_output=True,text=True)
  if x.returncode!=0 or x.stdout.strip()!='200':raise RuntimeError('UNAVAILABLE_NOT_NEGATIVE '+n)
  b=out.read_bytes();http=x.stdout.strip()
 assert len(b)==row['bytes'] and H(b)==row['sha256'],('SOURCE_CHANGED_NOT_ADMITTED',n)
 ledger.append({'name':n,'sha256':H(b),'bytes':len(b),'status':http});print(n,'EXACT_PUBLIC_SOURCE_BYTES',http,flush=True)
pat=re.compile(rb'tess[0-9]{13}-s([0-9]{4})-([0-9]{16})-[0-9]{4}-s_lc[.]fits'); used=set();stat=[]
for sec in (97,98):
 d={};ambig=set()
 for m in pat.finditer((dst/f'sector-{sec}.sh').read_bytes()):
  if int(m[1])!=sec:continue
  t=int(m[2]);f=m[0]
  if t<=0 or t in ambig:continue
  if t not in d:d[t]=f
  elif d[t]!=f:d.pop(t);ambig.add(t)
 chosen=[d[231717326]]
 for t,v in sorted(d.items()):
  if t==231717326 or t in used:continue
  chosen.append(v);used.add(t)
  if len(chosen)==1000:break
 n=f'fixture-sector-{sec}.txt';b=b'\n'.join(chosen)+b'\n';row=next(x for x in manifest['source_rows'] if x['name']==n)
 assert len(chosen)==1000 and len(b)==row['bytes'] and H(b)==row['sha256'];(dst/n).write_bytes(b)
shutil.copyfile(source,dst/'input-manifest.json');(dst/'source-receipt.json').write_text(json.dumps({'scope':manifest['scope'],'protectedAccess':False,'calibrationEligible':False,'results':ledger},indent=2));print('FROZEN_RESTRICTED_KNOWN_TCE_FIXTURE_READY',flush=True)
