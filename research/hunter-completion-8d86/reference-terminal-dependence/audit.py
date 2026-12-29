"""Private reference-only exact receipt join; publish aggregates only."""
from pathlib import Path
import collections as C,csv,hashlib,io,json,math,re,sys,zipfile
from fractions import Fraction
import numpy as np
H=lambda b:hashlib.sha256(b).hexdigest()
here=Path(__file__).parent
plan=json.loads((here/'PLAN.json').read_text())
source=Path(sys.argv[1]);geo=Path(sys.argv[2])
assert H(source.read_bytes())==plan['archive_sha256'] and H(geo.read_bytes())==plan['geometry_sha256']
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
   rows.append((g,{'A_uncensoredSDE':value(a['uncensoredSdeA']),'B_blindSDE':value(b['BblindSDE']),'B_fixedWeightedContrast':value(b['fixedBWeightedContrast']),'A_qualifies':flag(a['qualifiesA']),'B_repeat':flag(b['Brepeat']),'numeric_gate':flag(b['numericGatePass'])}))
 assert len(rows)==len(seen)==9978 and extra_pairs==1
def nchoose2(n):return n*(n-1)//2
def summarize(field,side,isflag):
 bys=C.defaultdict(list);byd=C.defaultdict(list)
 missing=0
 for g,v in rows:
  x=v[field]
  if x is None:missing+=1;continue
  k=g[side];bys[k[0]].append(x);byd[k].append(x)
 out={'available':len(rows)-missing,'missing':missing,'sectors':len(bys),'detectors':len(byd)}
 if isflag:
  out['positives']=sum(sum(v) for v in bys.values())
  out['same_sector_pairs']=sum(nchoose2(len(v)) for v in bys.values())
  out['same_detector_pairs']=sum(nchoose2(len(v)) for v in byd.values())
  out['same_sector_positive_pairs']=sum(nchoose2(sum(v)) for v in bys.values())
  out['same_detector_positive_pairs']=sum(nchoose2(sum(v)) for v in byd.values())
  for groups,nkey,pkey in [(bys,'same_sector_pairs','same_sector_positive_pairs'),(byd,'same_detector_pairs','same_detector_positive_pairs')]:
   direct_n=0;direct_p=0
   for v in groups.values():
    a=np.asarray(v,dtype=np.int64);i,j=np.triu_indices(len(a),1);direct_n+=len(i);direct_p+=int(np.sum(a[i]*a[j]))
   assert direct_n==out[nkey] and direct_p==out[pkey]
  e=sum((Fraction(nchoose2(len(v))*nchoose2(sum(bys[k[0]])),nchoose2(len(bys[k[0]]))) for k,v in byd.items() if len(bys[k[0]])>1),Fraction(0))
  out['conditional_uniform_placement_expected_same_detector_positive_pairs']=str(e)
  out['expected_decimal']=float(e)
 else:
  mean={k:math.fsum(v)/len(v) for k,v in bys.items()}
  def totals(groups,sector):
   N=0;products=[];squares=[]
   for k,v in groups.items():
    c=[x-mean[sector(k)] for x in v];n=len(c);N+=nchoose2(n)
    ss=math.fsum(x*x for x in c);s=math.fsum(c)
    products.append((s*s-ss)/2);squares.append((n-1)*ss/2)
   result=(N,math.fsum(products),math.fsum(squares))
   # Independent explicit enumeration of pair products, not the group-sum identity.
   direct_n=0;dp=[];ds=[]
   for k,v in groups.items():
    a=np.asarray(v,dtype=np.float64)-mean[sector(k)];i,j=np.triu_indices(len(a),1);direct_n+=len(i);dp.append(float(np.sum(a[i]*a[j])));ds.append(float(np.sum((a[i]**2+a[j]**2)/2)))
   assert direct_n==N and math.isclose(math.fsum(dp),result[1],rel_tol=1e-10,abs_tol=1e-8) and math.isclose(math.fsum(ds),result[2],rel_tol=1e-10,abs_tol=1e-8)
   return result
  S=totals(bys,lambda k:k);D=totals(byd,lambda k:k[0]);X=tuple(x-y for x,y in zip(S,D))
  for name,(n,num,den) in [('same_sector_all',S),('same_detector',D),('same_sector_different_detector',X)]:
   out[name]={'unordered_pairs':n,'centered_product_mean':num/n if n else None,'symmetric_centered_pair_correlation':num/den if den>0 else None}
 return out
# A score/qualifier grouped by A geometry, B values by B geometry; numeric terminal precursor by both sides separately.
out={'scope':plan['scope'],'plan_sha256':H((here/'PLAN.json').read_bytes()),'reference_roster':10000,'complete_scoped_pairs':len(rows),'unscoped_roster':10000-len(rows),'A_qualifies_and_B_repeat':sum(v['A_qualifies'] and v['B_repeat'] for _,v in rows),'summary':{},'certified_nulls':0,'FAP':None,'FPP':None,'NFPP':None,'protected_access':False,'new_photometry':0}
for f,s,flag in [('A_uncensoredSDE',0,False),('B_blindSDE',1,False),('B_fixedWeightedContrast',1,False),('A_qualifies',0,True),('B_repeat',1,True),('numeric_gate',0,True),('numeric_gate',1,True)]:
 out['summary'][f+('_sideB' if f=='numeric_gate' and s else '')]=summarize(f,s,flag)
print(json.dumps(out,indent=2,sort_keys=True,allow_nan=False))
