from pathlib import Path
import collections as C,csv,hashlib,json,math,re,sqlite3,subprocess
from fractions import Fraction as F
P=Path(__file__).parent.resolve();R=P.parent;H=lambda b:hashlib.sha256(b).hexdigest()
plan=json.loads((P/'PLAN.json').read_bytes());urls=json.loads((P/'SOURCE_URLS.json').read_bytes())
prior=json.loads((R/'RECOVERY_PLAN.json').read_bytes())
cdpp={};tces={};malformed={};sector_results={};metadata={}
def parse_csv(b):
 rd=csv.DictReader(x for x in b.decode('utf-8-sig').splitlines() if x.strip() and not x.startswith('#'));rd.fieldnames=[v.strip()for v in rd.fieldnames];return rd
def admitted(key,suffix):
 rec=P/(key+'.receipt.json');f=P/(key+suffix)
 if not rec.exists():return None
 r=json.loads(rec.read_bytes())
 if r['exit_code'] or not r['transfer'].startswith('200 '):return None
 b=f.read_bytes();assert len(b)==r['bytes']and H(b)==r['sha256']and r['url']==urls[key];metadata[key]={'bytes':len(b),'sha256':H(b),'url':r['url']};return b
for q in prior['receipts']:
 s=q['sector'];b=(R/f'CDPP-S{s}.csv').read_bytes();assert H(b)==q['sha256'];d={}
 for row in parse_csv(b):
  tic=int(row['ticid']);assert tic not in d and tic>0
  try:v=F(row['rrmscdpp01p0']);assert v>0
  except (ValueError,TypeError,ZeroDivisionError,AssertionError):v=None
  d[tic]=v
 cdpp[s]=d
 b=admitted(f'TCE-S{s}','.csv')
 if b is None:sector_results[str(s)]={'tce_table':'UNAVAILABLE_NOT_QUERIED_OR_PROVIDER_FAILURE','CDPP_rows':len(d)};continue
 assert f'#Sectors = s{s:04d}-s{s:04d}' in b.decode()[:500]
 a={};host_count=C.Counter();certain=set();uncertain=set();bad_sectors=C.Counter()
 for row in parse_csv(b):
  tic=int(row['ticid']);pn=int(row['tce_plnt_num']);key=row['tceid'];assert tic>0 and pn>0
  if row['sectors']==f's{s:04d}':certain.add(tic)
  else:uncertain.add(tic);bad_sectors[row['sectors']]+=1
  id_tic,id_pn=map(int,key.split('-'));assert (tic,pn)==(id_tic,id_pn) and key not in a
  a[key]=tic;host_count[tic]+=1
 tces[s]=certain;malformed[s]=uncertain-certain
 sr={'tce_rows':len(a),'tce_hosts':len(host_count),'tce_hosts_in_CDPP':len(set(host_count)&d.keys()),'tce_hosts_outside_CDPP':len(set(host_count)-d.keys()),'CDPP_rows':len(d),'sector_header_exact':True,'malformed_row_sector_fields':dict(bad_sectors),'unresolved_only_hosts':len(malformed[s])}
 # Optional independent official DRN authoritative counts entered separately after reading exact textual PDFs.
 sector_results[str(s)]=sr
pairs=[(t,x,y,cdpp[x][t],cdpp[y][t])for x in (31,32,33,34)for y in (105,106,107,108,109)for t in sorted(cdpp[x].keys()&cdpp[y].keys())]
hosts={t for t,*_ in pairs};visits={(t,s) for t,x,y,*_ in pairs for s in (x,y)}
assert len(pairs)==14869 and len(hosts)==6406 and len(visits)==20154
roster=''.join(f'{t}\n'for t in sorted(hosts)).encode();assert H(roster)==plan['frozen_public_frame_sha256']
strata={'all':pairs}
for dep in (50,80,120,300,800):
 strata[str(dep)]=[r for r in pairs if r[3] is not None and r[4] is not None and max((F(71,10)*F(r[3]))**2,(F(71,10)*F(r[4]))**2)<=dep**2*14]
assert [len(strata[str(x)])for x in (50,80,120,300,800)]==[52,302,1221,6585,10064]
joint={};b=admitted('DRN128-TARGETINFO','.txt')
if b is not None:
 pdf=admitted('DRN128-PDF','.pdf');assert pdf is not None
 drntext=re.sub(r'\s+',' ',subprocess.check_output(['pdftotext','-layout',str(P/'DRN128-PDF.pdf'),'-']).decode())
 assert re.search(r'light curves of 8476 targets observed in Sectors 1.?92 were subjected to the transit search',drntext) and '3973 TCEs' in drntext and '2437' in drntext
 txt=b.decode();assert 'minSector: 1' in txt and 'maxSector: 92' in txt
 for ln in txt.splitlines():
  if not ln.strip()or ln.startswith('#'):continue
  t,mask,tce,dv=ln.split();t=int(t);assert t not in joint and len(mask)==92 and set(mask)<={'0','1'} and tce in ('0','1') and dv in ('0','1')
  joint[t]=(mask,int(tce),int(dv))
 assert len(joint)==8476 and sum(x[1] for x in joint.values())==2437
 assert C.Counter(x[0].count('1')for x in joint.values())=={2:5347,3:1907,4:892,5:240,6:90}
 printjoint={'targets_searched':len(joint),'targets_with_TCE':sum(x[1]for x in joint.values()),'targets_completed_DV':sum(x[2]for x in joint.values()),'mask_sectors_with_any_data': [s for s in range(1,93) if any(x[0][s-1]=='1'for x in joint.values())],'documented_max_sector':92}
else:printjoint={'status':'UNAVAILABLE_NOT_COMPARED'}
# Single-sector TCE rows and denominator are different evidence: the exact report count
# comparison is verified only for sectors with an explicit DRN declaration and a complete table.
dec=P/'DRN_COUNTS.json';declared=json.loads(dec.read_text()) if dec.exists() else {}
for s,rec in declared.items():
 b=admitted('DRN-S'+s,'.pdf');assert b is not None and H(b)==rec['pdf_sha256'];sr=sector_results[s]
 sr['DRN_declarations']={k:v for k,v in rec.items()if k!='pdf_sha256'}
 if 'tce_rows'in sr:
  sr['exact_DRN_CDPP_row_count_match']=sr['CDPP_rows']==rec['searched']
  sr['exact_DRN_event_and_host_counts_match']=sr['tce_rows']==rec['events'] and sr['tce_hosts']==rec['hosts_with_TCE']
  sr['denominator_count_reconciled_NOT_exact_membership']=sr['exact_DRN_CDPP_row_count_match']and sr['exact_DRN_event_and_host_counts_match']and sr['tce_hosts_outside_CDPP']==0
good={int(s) for s,r in sector_results.items()if r.get('denominator_count_reconciled_NOT_exact_membership')}
# Parity: literal Python intersections and independent SQLite joins over exact public frame.
out={}
db=sqlite3.connect(':memory:');db.executescript('create table e(t integer,s integer,primary key(t,s));create table p(stratum text,t integer,a integer,b integer,primary key(stratum,t,a,b));create table q(t integer primary key,tce integer,dv integer,mask text);create table bad(t integer,s integer,primary key(t,s));')
db.executemany('insert into e values (?,?)',((t,s)for s,ids in tces.items()for t in ids));db.executemany('insert into p values (?,?,?,?)',((n,t,a,b)for n,ps in strata.items()for t,a,b,*_ in ps))
db.executemany('insert into bad values (?,?)',((t,s)for s,ids in malformed.items()for t in ids))
db.executemany('insert into q values (?,?,?,?)',((t,x[1],x[2],x[0])for t,x in joint.items()))
for n,ps in strata.items():
 hs={t for t,*_ in ps};pv={(t,s)for t,a,b,*_ in ps for s in (a,b)}
 state=C.Counter();hits=set();verified_noTCE=[];history=C.Counter()
 for t,a,b,*_ in ps:
  if a not in tces or b not in tces:state['table_unavailable']+=1;continue
  ea=t in tces[a];eb=t in tces[b]
  if t in malformed[a] or t in malformed[b]:state['ambiguous_event_sector_metadata']+=1;continue
  k='both'if ea and eb else 'A_only'if ea else 'B_only'if eb else 'neither_listed'
  state[k]+=1
  if ea or eb:hits.add(t)
  if not ea and not eb and a in good and b in good:verified_noTCE.append(t)
 for t in hs:
  if t not in joint:history['not_in_available_joint_search' if joint else 'joint_table_unavailable']+=1
  else:
   mask,val,dv=joint[t];history['joint_TCE' if val else 'joint_noTCE']+=1
   history['joint_contains_early_visit']+=int(any(mask[s-1]=='1' for s in (31,32,33,34) if (t,s)in pv))
 # SQLite exact count of any verified event across all pairs, including partially available tables.
 sql=db.execute('select count(*) from p where stratum=? and exists(select 1 from e where e.t=p.t and e.s in (p.a,p.b)) and not exists(select 1 from bad where bad.t=p.t and bad.s in (p.a,p.b)) and p.a in (%s) and p.b in (%s)'%(','.join(map(str,sorted(tces)))or'null',','.join(map(str,sorted(tces)))or'null'),(n,)).fetchone()[0]
 assert sql==sum(state[k]for k in ('A_only','B_only','both'))
 assert db.execute('select count(distinct p.t) from p join q on p.t=q.t where p.stratum=? and q.tce=1',(n,)).fetchone()[0]==history['joint_TCE']
 out[n]={'hosts':len(hs),'paired_visits':len(ps),'distinct_visits':len(pv),'paired_TCE_status':dict(state),'hosts_with_paired_TCE':len(hits),'paired_visits_no_listed_TCE_with_count_reconciled_denominators':len(verified_noTCE),'hosts_with_at_least_one_such_pair':len(set(verified_noTCE)),'joint_historical':dict(history)}
print(json.dumps({'scope':plan['scope'],'plan_sha256':H((P/'PLAN.json').read_bytes()),'official_files_verified':metadata,'sectors':sector_results,'joint_DRN128':printjoint,'public_hosts':6406,'paired_visits':14869,'distinct_visits':20154,'strata':out,'independent_SQLite_count_parity':True,'protected_access':False,'scientific_eligible_hosts':0,'certified_independent_nulls':0,'FAP':None,'FPP':None,'NFPP':None},sort_keys=True,indent=2))
