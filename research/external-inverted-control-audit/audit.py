"""Public external inversion evidence: counts and code-path adjudication, NOT Hunter calibration."""
import csv,hashlib,collections,json,pathlib,sqlite3,ast,math,struct
import numpy as np
from scipy.stats import beta
P=pathlib.Path(__file__).parent;R=P.parent;H=lambda b:hashlib.sha256(b).hexdigest()
pins={'README.md':'3f8454a531dcdfc8f2ec0b5bcaca237804a5c5ad24e23b2df2a3a5ee6cf0b82b','false_alarm_classifier.md':'2f07232d4047c4ea1336a36a4db640de960498150146a856758d8a06d6f735b4','false_alarms.csv':'55277717254bc41d6884e8233d048c526446765a306c3337c0193c74402a53aa','search.py':'4625187ad3c9527a24186e044a6bed641b74121c05d45a0820e711ddf24674df','run_shard.py':'ac5b96e807d38f11ee1836266ea7d1b6411d9a0c2e997241e08a1744ebd4a41d','fa_classifier.py':'f2097aed466c27fbd4f1a65e7facf6a43f5b92e30140d35acf44b4bfd20a722b','collect.py':'856d0cf8f33b12ade7fcf6faa226fc775f0abf70136492aca9e3da9a342a167d'}
for f,h in pins.items():assert H((P/f).read_bytes())==h
source=(P/'search.py').read_text();assert source.index('ok &= r < 4 * sig')<source.index('if INVERT:')<source.index('r = -r')
fn=next(n for n in ast.parse(source).body if isinstance(n,ast.FunctionDef)and n.name=='robust_std');exec(compile(ast.Module(body=[fn],type_ignores=[]),'exact_external_robust_std','exec'),globals())
rows=list(csv.DictReader((P/'false_alarms.csv').open()));assert len(rows)==1033
assert len({(x['tic'],x['rank'],x['inv_set'])for x in rows})==len(rows)
for x in rows:
 assert float(x['bls_snr'])>=7.5 and x['band']==('hi'if float(x['bls_snr'])>=9 else 'low')
 assert float(x['MES'])>=7.1 and float(x['chi2_sec'])<=5 and float(x['rp'])<=20
con=sqlite3.connect(':memory:');con.execute('CREATE TABLE r(tic TEXT, inv TEXT, band TEXT, pixel TEXT)');con.executemany('INSERT INTO r VALUES (?,?,?,?)',[(x['tic'],x['inv_set'],x['band'],x['pixel_check'])for x in rows]);sql=list(con.execute('SELECT inv,band,pixel,count(*),count(distinct tic) FROM r GROUP BY inv,band,pixel ORDER BY inv,band,pixel'))
groups=collections.defaultdict(list)
for x in rows:groups[x['inv_set'],x['band'],x['pixel_check']].append(x)
assert sql==[(a,b,c,len(v),len({x['tic']for x in v}))for (a,b,c),v in sorted(groups.items())]
s1={x['tic']for x in rows if x['inv_set']=='1'};s2={x['tic']for x in rows if x['inv_set']=='2'};assert not s1&s2 and len(s1|s2)==1031
# Exact interval illustrations for the reported denominator only, under conditional iid premise.
def upper(k,n):return 1. if k==n else float(beta.ppf(.975,k+1,n-k))
def lower(k,n):return 0. if k==0 else float(beta.ppf(.025,k,n-k+1))
def subset(inv,band,px):
 return [x for x in rows if (inv is None or x['inv_set']==inv) and (band is None or x['band']==band) and (px is None or x['pixel_check']==px)]
summary=[]
for inv,N in [('1',399408),('2',399361),(None,798769)]:
 for band,px in [(None,None),('hi','clean'),('low','clean')]:
  s=subset(inv,band,px);n=len({x['tic']for x in s});summary.append(dict(sample=inv or 'pooled',reported_denominator=N,band=band or 'all',pixel=px or 'all',signals=len(s),unique_tic=n,conditional_binomial_upper_97_5=upper(n,N),conditional_binomial_lower_97_5=lower(n,N)))
# Actual earlier public regression, apply only the external clip/inversion stage to already preserved photometric residuals.
# This is a counterfactual isolated preprocessing demonstration, never an external full pipeline replay.
raw=(R/'terminal-pooled-gls-reconstruction/LOCAL_INPUT.bin').read_bytes();assert H(raw)=='86e2c357d810358196e59bb619792246dafbdb582d91bce73817fcc4889c6ceb'
pos=4;clip=[]
for _ in range(2):
 di,=struct.unpack_from('>i',raw,pos);pos+=4
 for j in range(2):
  side,n=struct.unpack_from('>ci',raw,pos);pos+=5;data=np.frombuffer(raw,'>f8',count=3*n,offset=pos).reshape(n,3).astype(float);pos+=24*n
  y=data[:,1];sig=robust_std(y);threshold=4*sig;assert sig>0;kept=y[y<threshold];flipped=-kept
  original_negative=int(np.sum(kept<=-threshold));inverted_negative=int(np.sum(flipped<=-threshold));assert inverted_negative==0
  assert original_negative==sum(float(z)<=-threshold for z in y)
  clip.append(dict(dataset=di,side=side.decode(),rows=n,robust_scale=float(sig),upward_removed=int(n-len(kept)),negative_tail_original=original_negative,negative_tail_after_inversion=inverted_negative))
print(json.dumps(dict(scope='EXTERNAL_INVERSION_CHALLENGE_NOT_HUNTER_NULL_CALIBRATION',repository_commit='e2eee928fd621f75c1621f6b4206d34bb222ae59',input_sha256=pins,total_signals=len(rows),unique_scored_hosts=len(s1|s2),scored_cross_sample_overlap=0,full_denominator_roster_available=False,reported_denominator=798769,conditional_external_count_summary=summary,counts=[dict(sample=a,band=b,pixel=c,rows=d,hosts=e)for a,b,c,d,e in sql],clean_holdout_zero_of_35_conditional_upper_97_5=upper(0,35),clip_before_inversion=True,actual_public_regression_clip_counterfactual=clip,qualified_Hunter_nulls=0,FAP=None,protected_access=False),indent=2,sort_keys=True))
