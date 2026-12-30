"""Private reference-only exact receipt join; publish aggregates only."""
from pathlib import Path
import collections as C,csv,hashlib,io,json,math,re,sys,zipfile
from fractions import Fraction
import numpy as np
H=lambda b:hashlib.sha256(b).hexdigest()
here=Path(__file__).parent
plan=json.loads((here/'PLAN.json').read_text())
source=Path(sys.argv[1]);geo=Path(sys.argv[2])
assert H(source.read_bytes())==plan['archive_sha256'] and H(geo.read_bytes())==plan['reference_geometry_sha256']
geometry={}
for l in geo.open():
 x=json.loads(l)['acquisition'];k=(str(x['tic']),x['side'])
 assert k not in geometry;geometry[k]=x
assert len(geometry)==20000
def tab(raw):
 return list(csv.DictReader(io.StringIO(raw.decode()),delimiter='\t'))
rows=[]
with zipfile.ZipFile(source) as z:
 manifest={}
 for line in z.read('SHA256SUMS.txt').decode().splitlines():
  h,n=line.split(maxsplit=1);n=n.lstrip('*').removeprefix('./');assert n not in manifest;manifest[n]=h
 def read(n):
  b=z.read(n);assert H(b)==manifest[n];return b
 q=json.loads(read('processing/REFERENCE-QUEUE.json'));assert len(q)==10000 and all(x['role']=='REFERENCE' for x in q)
 roster={str(x['tic']):x for x in q};assert len(roster)==10000
 paths=sorted(n for n in manifest if re.fullmatch(r'processing/replay-\d{4}-\d+/A-frozen.tsv',n));assert len(paths)==836
 seen=set();extra_pairs=0
 for n in paths:
  stem=n.rsplit('/',1)[0];ar=read(n);br=read(stem+'/B-fixed.tsv');pr=read(stem+'/PRODUCTS.tsv')
  seal=read(stem+'/A-SEAL.sha256').decode();assert re.match(r'^'+H(ar)+r'\s',seal)
  A=tab(ar);B=tab(br);P=tab(pr);ai={r['tic']:r for r in A};bi={r['tic']:r for r in B};pi={(r['tic'],r['side']):r for r in P}
  assert len(A)==len(ai)==len(B)==len(bi) and ai.keys()==bi.keys() and len(P)==len(pi)
  expected={(t,s) for t in ai for s in ('A','B')};assert expected<=pi.keys()
  extra=set(pi)-expected;extra_tics={t for t,s in extra};assert extra=={(t,s) for t in extra_tics for s in ('A','B')};extra_pairs+=len(extra_tics)
  assert all(t in roster for t in extra_tics)
  for t,a in ai.items():
   assert t in roster and t not in seen;seen.add(t);b=bi[t]
   assert a['qualifiesA']==b['Aqualifies']
   g=[]
   for s in ['A','B']:
    pp=pi[t,s];gg=geometry[t,s];rr=roster[t]
    assert pp['filename']==rr['file'+s]==gg['filename'] and int(pp['sector'])==int(rr['sector'+s])==int(gg['sector'])
    assert pp['sha256']==gg['sha256'] and int(pp['bytes'])==int(gg['bytes']) and gg['status']=='TRANSFERRED_VERIFIED'
    g.append(tuple(int(gg[k]) for k in ('sector','camera','ccd')))
   assert g[0]!=g[1]
   def value(v):
    if v in ('null','','None','NaN'):return None
    d=float(v);return d if math.isfinite(d) else None
   def flag(v):
    assert v in ('true','false');return int(v=='true')
   rows.append((g,{'A':a,'B':b,'A_uncensoredSDE':value(a['uncensoredSdeA']),'B_blindSDE':value(b['BblindSDE']),'B_fixedWeightedContrast':value(b['fixedBWeightedContrast']),'A_qualifies':flag(a['qualifiesA']),'B_repeat':flag(b['Brepeat']),'numeric_gate':flag(b['numericGatePass'])}))
 assert len(rows)==len(seen)==9978 and extra_pairs==1
import sqlite3
from fractions import Fraction as F
A=[v['A'] for _,v in rows]; B=[v['B'] for _,v in rows]
assert len(A)==len(B)==9978
# TSV column order isn't assumed; recorded TIC is a local join key only.
def x(a,b):return (a['qualifiesA']=='true',b['BblindQualified']=='true')
def cnt(vals):return dict(C.Counter(vals))
def state_of(v):return v['stateA'], v['significantA']
for a,b in zip(A,B):assert a['tic']==b['tic']
quad=cnt('A'+str(int(x(a,b)[0]))+'B'+str(int(x(a,b)[1])) for a,b in zip(A,B))
assert quad=={'A0B0':9926,'A1B0':22,'A1B1':16,'A0B1':14}
censor=cnt((b['BfixedStatus']+'|'+('MEASURED' if value else 'UNAVAILABLE')) for b in B for value in [b['fixedBWeightedContrast'] not in ('null','','None','NaN')]);assert sum(v for k,v in censor.items() if k.endswith('UNAVAILABLE'))==7208
# Exact rational comparisons using original decimal representations; no new search.
def val(s):
 try:return F(s)
 except (ValueError,ZeroDivisionError):return None

def relation(a,b):
 p,q=val(a['fitP']),val(b['BblindP']);
 if not p or not q or p<=0 or q<=0:return 'UNAVAILABLE'
 r=max(p,q)/min(p,q)
 if r<=F(101,100):return 'DIRECT_1_PERCENT_CONTEXT'
 if F(198,100)<=r<=F(202,100):return 'HARMONIC_2_CONTEXT'
 if F(297,100)<=r<=F(303,100):return 'HARMONIC_3_CONTEXT'
 return 'OTHER'
def phase(a,b):
 if relation(a,b)!='DIRECT_1_PERCENT_CONTEXT':return 'NOT_DIRECT'
 p,t,u,d,e=map(val,[a['fitP'],a['fitT0'],b['BblindEpoch'],a['fitHours'],b['BblindHours']]);
 if any(z is None for z in [p,t,u,d,e]) or p<=0 or d<=0 or e<=0:return 'UNAVAILABLE'
 n=(u-t)/p; k=round(n); delta=abs(u-t-k*p)
 return 'WITHIN_SUM_HALF_DURATIONS' if delta<=(d+e)/48 else 'OUTSIDE_SUM_HALF_DURATIONS'

def group(pairs):
 return {'n':len(pairs),'A_state':cnt(a['stateA'] for a,b in pairs),'B_blind_state':cnt(b['BblindState'] for a,b in pairs),'fixed_B_status':cnt(b['BfixedStatus'] for a,b in pairs),'first_failure':cnt(b['firstFailure'] for a,b in pairs),'period':cnt(relation(a,b) for a,b in pairs),'phase':cnt(phase(a,b) for a,b in pairs),'B_repeated':sum(b['Brepeat']=='true' for a,b in pairs),'numeric_pass':sum(b['numericGatePass']=='true' for a,b in pairs)}
pairs=list(zip(A,B)); groups={'both_significant':group([(a,b) for a,b in pairs if a['significantA']=='true' and b['BblindState']=='SIGNIFICANT_TRANSIT']),'A_only_qualifies':group([(a,b) for a,b in pairs if x(a,b)==(True,False)]),'B_only_qualifies':group([(a,b) for a,b in pairs if x(a,b)==(False,True)]),'both_qualify':group([(a,b) for a,b in pairs if x(a,b)==(True,True)])}
# SQLite independent tabulation of all original state and qualification fields.
db=sqlite3.connect(':memory:');db.execute('create table j (stA text, stB text, qA int,qB int, fixed text, missing int, failure text, repeat int, numeric int, fitA real, fitB real)')
def fl(s):
 try:return float(s)
 except (ValueError,TypeError):return None
db.executemany('insert into j values(?,?,?,?,?,?,?,?,?,?,?)',[(a['stateA'],b['BblindState'],int(x(a,b)[0]),int(x(a,b)[1]),b['BfixedStatus'],int(b['fixedBWeightedContrast'] in ('null','','None','NaN')),b['firstFailure'],int(b['Brepeat']=='true'),int(b['numericGatePass']=='true'),fl(a['fitP']),fl(b['BblindP'])) for a,b in pairs]);assert dict((f'A{i}B{j}',n) for i,j,n in db.execute('select qA,qB,count(*) from j group by qA,qB'))==quad
assert {s+'|'+('UNAVAILABLE' if m else 'MEASURED'):n for s,m,n in db.execute('select fixed,missing,count(*) from j group by fixed,missing')}==censor
for g,condition in [('both_significant',"stA='SIGNIFICANT_TRANSIT' and stB='SIGNIFICANT_TRANSIT'"),('A_only_qualifies','qA=1 and qB=0'),('B_only_qualifies','qA=0 and qB=1'),('both_qualify','qA=1 and qB=1')]:
 assert db.execute('select count(*) from j where '+condition).fetchone()[0]==groups[g]['n']
 assert dict(db.execute('select fixed,count(*) from j where '+condition+' group by fixed'))==groups[g]['fixed_B_status']
 assert dict(db.execute('select failure,count(*) from j where '+condition+' group by failure'))==groups[g]['first_failure']
 assert db.execute('select count(*) from j where '+condition+' and min(fitA,fitB)>0 and max(fitA,fitB)<=1.01*min(fitA,fitB)').fetchone()[0]==groups[g]['period'].get('DIRECT_1_PERCENT_CONTEXT',0)
# independent binary64 nearest-cycle computation for every direct-period row
for a,b in pairs:
 if relation(a,b)!='DIRECT_1_PERCENT_CONTEXT': continue
 pp,tt,uu,dd,ee=(fl(z) for z in (a['fitP'],a['fitT0'],b['BblindEpoch'],a['fitHours'],b['BblindHours']))
 result='UNAVAILABLE' if any(z is None or not math.isfinite(z) for z in [pp,tt,uu,dd,ee]) or min(pp,dd,ee)<=0 else ('WITHIN_SUM_HALF_DURATIONS' if abs(uu-tt-round((uu-tt)/pp)*pp)<=(dd+ee)/48 else 'OUTSIDE_SUM_HALF_DURATIONS')
 assert phase(a,b)==result
print(json.dumps({'scope':plan['scope'],'complete_scoped_pairs':9978,'original_roster':10000,'unscoped':22,'blind_qualification':quad,'fixed_B_censoring':censor,'groups':groups,'B_blind_significant_when_A_not_significant':sum(a['significantA']=='false' and b['BblindState']=='SIGNIFICANT_TRANSIT' for a,b in pairs),'certified_nulls':0,'FAP':None,'FPP':None,'NFPP':None,'protected_access':False,'new_photometry':0},sort_keys=True,indent=2))
