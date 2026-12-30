"""Duration diagnostics for unchanged public strata; no selection or protected access."""
import csv,hashlib,json,pathlib,math,sqlite3,statistics
from fractions import Fraction as F
P=pathlib.Path(__file__).resolve().parent; R=P.parent; H=lambda b:hashlib.sha256(b).hexdigest()
raw=(P/'PLAN.json').read_bytes(); assert H(raw)=='34c432b8e7db8491d3432ea8c8b4b95aea47c18f811f8ea988cfcfd8f5f7ba4c'; plan=json.loads(raw)
dur=[F(str(x)) for x in plan['durations_hours']]; cols=[f'rrmscdpp{int(h):02}p{int((h%1)*10)}' for h in dur]; depths=plan['frozen_depths_ppm']; d={}
def positive(x):
 try:
  y=F(x)
  return y if y>0 else None
 except (ValueError,TypeError,ZeroDivisionError): return None
for x in json.loads((R/'RECOVERY_PLAN.json').read_bytes())['receipts']:
 s=x['sector']; b=(R/f'CDPP-S{s}.csv').read_bytes(); assert H(b)==x['sha256']
 rd=csv.DictReader(z for z in b.decode('utf-8-sig').splitlines() if z.strip() and not z.startswith('#')); rd.fieldnames=[v.strip() for v in rd.fieldnames]
 rows={}
 for v in rd:
  t=int(v['ticid']); assert t not in rows; rows[t]=tuple(positive(v[col]) for col in cols)
 d[s]=rows
pairs=[(t,x,y) for x in (31,32,33,34) for y in (105,106,107,108,109) for t in sorted(d[x].keys()&d[y].keys())]
assert len(pairs)==14869 and len({t for t,*_ in pairs})==6406
mes2=F(71,10)**2
def passes(p,i,depth):
 t,a,b=p; v=d[a][t][i]; w=d[b][t][i]
 return v is not None and w is not None and max(v*v,w*w)*mes2<=depth**2*14
def q(v):
 return None if not v else {'median':round(statistics.median(v),6),'minimum':round(min(v),6),'maximum':round(max(v),6),'fraction_above_ideal_white':round(sum(x>1 for x in v)/len(v),6)}
out={}
with sqlite3.connect(':memory:') as db:
 db.executescript('CREATE TABLE p(depth INTEGER,t INTEGER,a INTEGER,b INTEGER,i INTEGER,pass INTEGER,finite INTEGER,PRIMARY KEY(depth,t,a,b,i));')
 for depth,np,nh in zip(depths,[52,302,1221,6585,10064],[25,148,547,2933,4502]):
  base=[p for p in pairs if passes(p,1,depth)]; assert len(base)==np and len({t for t,*_ in base})==nh
  visits={(t,s) for t,a,b in base for s in (a,b)}; stats={}
  for i,h in enumerate(dur):
   finite=[p for p in base if d[p[1]][p[0]][i] is not None and d[p[2]][p[0]][i] is not None]
   good=[p for p in finite if passes(p,i,depth)]
   ratios=[float(d[s][t][i]/d[s][t][1])*math.sqrt(float(h)) for t,s in visits if d[s][t][i] is not None]
   db.executemany('INSERT INTO p VALUES(?,?,?,?,?,?,?)',((depth,t,a,b,i,int(passes((t,a,b),i,depth)),int(d[a][t][i] is not None and d[b][t][i] is not None)) for t,a,b in base))
   count=db.execute('SELECT sum(finite),sum(pass),count(distinct case when pass=1 then t end) FROM p WHERE depth=? and i=?',(depth,i)).fetchone()
   assert count==(len(finite),len(good),len({t for t,*_ in good}))
   stats[str(float(h))]={'finite_pairs':len(finite),'contextual_pass_pairs':len(good),'contextual_pass_hosts':count[2],'finite_unique_visits':len(ratios),'white_scaling_context':q(ratios)}
  out[str(depth)]={'unchanged_pairs':np,'unchanged_hosts':nh,'unique_visits':len(visits),'duration':stats}
# Supplementary whole-frame context, explicitly descriptive, not selection.
visits={(t,s) for t,a,b in pairs for s in (a,b)}; full={}
for i,h in enumerate(dur):
 ratios=[float(d[s][t][i]/d[s][t][1])*math.sqrt(float(h)) for t,s in visits if d[s][t][i] is not None and d[s][t][1] is not None]
 full[str(float(h))]={'finite_unique_visits':len(ratios),'white_scaling_context':q(ratios)}
print(json.dumps({'whole_frame_supplementary_context':full,'whole_frame_unique_visits':len(visits),'plan_sha256':H(raw),'public_frame_pairs':len(pairs),'public_frame_hosts':6406,'strata':out,'independent_SQLite_count_parity':True,'new_cohort_selected':False,'protected_access':False,'provider_requests':0,'photometry_downloads':0,'FAP':None,'FPP':None,'NFPP':None,'certified_independent_nulls':0},sort_keys=True,indent=2))
