"""Restore only nine missing public CDPP tables, exact previous bytes; no protected roster read."""
import collections,concurrent.futures,hashlib,json,pathlib,subprocess,time,csv
from fractions import Fraction as F
P=pathlib.Path(__file__).resolve().parent;H=lambda b:hashlib.sha256(b).hexdigest();b=(P/'RECOVERY_PLAN.json').read_bytes();assert H(b)=='6d6713e13d8408dc405ef896b1de1fe573af0596dcfc8599e819d5522a20d737';p=json.loads(b);expected=p['receipts'];assert len(expected)==9
# No blind/protected data access. Fresh duplicate only to recover missing original public bytes after computer reset.
def fetch(r):
 s=r['sector'];f=P/f'CDPP-S{s}.csv';m=P/f'CDPP-S{s}.REQUEST_STARTED';assert not m.exists() and not f.exists();m.write_text('restore original published public table\n');t=time.monotonic();q=subprocess.run(['curl','-sS','--connect-timeout','12','--max-time','50','--max-filesize','4194304','-D',str(P/f'CDPP-S{s}.headers'),'-o',str(f),'-w','%{http_code}',r['url']],capture_output=True,text=True);raw=f.read_bytes()if f.exists()else b'';h=H(raw);return {'sector':s,'http':q.stdout.strip(),'curl_exit':q.returncode,'bytes':len(raw),'sha256':h,'matches_original':q.returncode==0 and q.stdout.strip()=='200' and h==r['sha256'],'elapsed':round(time.monotonic()-t,3)}
res=[]
for i in range(0,len(expected),2):
 with concurrent.futures.ThreadPoolExecutor(max_workers=2)as e:batch=list(e.map(fetch,expected[i:i+2]));res.extend(batch)
 (P/'RECOVERY_ACQUISITION.json').write_text(json.dumps({'plan_sha256':H(b),'receipts':res},sort_keys=True,indent=2)+'\n')
 if not all(r['matches_original']for r in batch):break
 print('verified',len(res),'of',len(expected),flush=True)
if len(res)!=9 or not all(r['matches_original']for r in res):raise SystemExit('Stop: incomplete original byte recovery')
sets={};n={}
for r in expected:
 sec=r['sector'];f=P/f'CDPP-S{sec}.csv';raw=f.read_bytes();assert H(raw)==r['sha256'];ls=raw.decode('utf-8-sig').splitlines();assert any(f'Sector: {sec};'in x and 'Native Cadence: 2-min;'in x for x in ls[:5]);reader=csv.DictReader(x for x in ls if x.strip()and not x.startswith('#'));reader.fieldnames=[x.strip()for x in reader.fieldnames];seen=set();good=set()
 for row in reader:
  t=int(row['ticid']);assert t not in seen;seen.add(t)
  try:f=F(row['rrmscdpp01p0']);assert f>0
  except (ValueError,TypeError,ZeroDivisionError,AssertionError):continue
  if (F(71,10)*f)**2<=F(50**2*14):good.add(t)
 sets[sec]=good;n[sec]={'rows':len(seen),'optimistic_50ppm_rows':len(good)}
a=set.union(*(sets[s]for s in (31,32,33,34)));b2=set.union(*(sets[s]for s in (105,106,107,108,109)));joint=a&b2;maskpairs=sum(len(sets[a]&sets[b])for a in (31,32,33,34)for b in (105,106,107,108,109));raw=(json.dumps(sorted(joint),separators=(',',':'))+'\n').encode();h=H(raw);exact=h==p['prior_frozen_25_sha256'];
if exact:
 out=P/'LOCAL_RECOVERED_FROZEN_WEAK_50PPM.json';out.write_bytes(raw);out.chmod(0o600);assert len(joint)==25
print(json.dumps({'scope':p['scope'],'sector_counts':n,'public_CDPP_only_candidate_hosts':len(joint),'public_CDPP_only_candidate_pairs':maskpairs,'candidate_roster_sha256':h,'exact_prior_frozen_25_match':exact,'no_changed_roster':True,'protected_access':False,'photometry_downloads':0},sort_keys=True,indent=2))
