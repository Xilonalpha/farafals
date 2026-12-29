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
   rows.append((t,g,{'A_uncensoredSDE':value(a['uncensoredSdeA']),'B_blindSDE':value(b['BblindSDE']),'B_fixedWeightedContrast':value(b['fixedBWeightedContrast']),'A_qualifies':flag(a['qualifiesA']),'B_repeat':flag(b['Brepeat']),'numeric_gate':flag(b['numericGatePass'])}))
 assert len(rows)==len(seen)==9978 and extra_pairs==1
from scipy.stats import rankdata
cdpp=Path(sys.argv[3]);assert H(cdpp.read_bytes())==plan['cdpp_archive_sha256']
assert H((here.parent/'reference-terminal-dependence/audit.py').read_bytes())==plan['reference_join_script_sha256']
with zipfile.ZipFile(cdpp) as z:
 manifest={}
 for line in z.read('delivery/SHA256SUMS.txt').decode().splitlines():
  h,n=line.split(maxsplit=1);n=n.lstrip('*').removeprefix('./');manifest[n]=h
 n='delivery/REFERENCE-PRODUCT-CDPP.tsv';b=z.read(n);h=manifest.get(n) or manifest.get(n.removeprefix('delivery/'));assert H(b)==h
 cd=tab(b);assert len(cd)==20000 and len({(x['tic'],x['side']) for x in cd})==20000
 cd={(x['tic'],x['side']):x for x in cd}
def positive(s):
 try:v=float(s);return v if math.isfinite(v) and v>0 else None
 except (TypeError,ValueError):return None
exact=0;good=0;covar={}
for t,g,v in rows:
 a,b=cd[t,'A'],cd[t,'B'];r=[a,b];ok=True
 for side,x,gg in zip(('A','B'),r,g):
  xg=geometry[t,side];ok=ok and x['hunter_file']==xg['filename'] and x['hunter_sha256']==xg['sha256'] and x['sector']==str(gg[0])
 if not ok:continue
 exact+=1
 d=[positive(x['rrmscdpp01p0']) for x in r];m=[positive(x['tmag']) for x in r]
 if any(x is None for x in d+m):continue
 good+=1;covar[t]=[math.log(d[0]),math.log(d[1]),(m[0]+m[1])/2]
def group_indices(keys):
 d=C.defaultdict(list)
 for i,k in enumerate(keys):d[k].append(i)
 return [np.asarray(v,dtype=int) for v in d.values()]
def center(x,blocks):
 y=np.array(x,copy=True,dtype=float)
 for idx in blocks:y[idx]-=np.mean(y[idx],axis=0)
 return y
def corr(x,y):
 xx=x-np.mean(x);yy=y-np.mean(y);den=math.sqrt(float(xx@xx)*float(yy@yy));return float(xx@yy/den) if den>0 else None
def cross_centered(x,y,groups):
 X=center(x,groups);Y=center(y,groups)
 xx=float(X@X);yy=float(Y@Y);num=float(X@Y)
 # ordered distinct-host within exact detector-pair comparison, with its own symmetric denominator
 pn=0;px=py=pnumer=0.;direct=0.
 for ix in groups:
  a=X[ix];b=Y[ix];n=len(ix);pn+=n*(n-1);pnumer+=float(a.sum()*b.sum()-a@b);px+=(n-1)*float(a@a);py+=(n-1)*float(b@b)
  direct+=float(np.sum(a[:,None]*b[None,:])-a@b)
 assert math.isclose(direct,pnumer,abs_tol=1e-8,rel_tol=1e-10)
 return {'matched_centered_correlation':num/math.sqrt(xx*yy) if xx*yy>0 else None,'cross_distinct_host_ordered_pairs':pn,'cross_centered_correlation':pnumer/math.sqrt(px*py) if px*py>0 else None}
def summarize(field):
 selected=[(t,g,v['A_uncensoredSDE'],v[field]) for t,g,v in rows if v['A_uncensoredSDE'] is not None and v[field] is not None]
 xx=np.array([a for t,g,a,b in selected]);yy=np.array([b for t,g,a,b in selected]);xrank=rankdata(xx);yrank=rankdata(yy)
 sk=[(g[0][0],g[1][0]) for t,g,a,b in selected];dk=[tuple(g) for t,g,a,b in selected];sg=group_indices(sk);dg=group_indices(dk)
 n=len(xx);k=math.ceil(.01*n);xt=np.sort(xx)[-k];yt=np.sort(yy)[-k];ax=xx>=xt;by=yy>=yt
 numerator=sum(Fraction(int(ax[idx].sum())*int(by[idx].sum()),len(idx)) for idx in dg)
 out={'available':n,'missing':len(rows)-n,'raw_pearson':corr(xx,yy),'raw_spearman':corr(xrank,yrank),'sector_pair_strata':len(sg),'detector_pair_strata':len(dg),'detector_pair_singletons':sum(len(v)==1 for v in dg),'sector_centered_pearson':corr(center(xx,sg),center(yy,sg)),'sector_centered_rank_correlation':corr(center(xrank,sg),center(yrank,sg)),'detector_centered_pearson':cross_centered(xx,yy,dg),'detector_centered_rank':cross_centered(xrank,yrank,dg),'top_one_percent_rank_diagnostic':{'A_count_including_ties':int(ax.sum()),'B_count_including_ties':int(by.sum()),'matched_overlap':int((ax&by).sum()),'hypothetical_within_detector_pair_expected_overlap':float(numerator),'not_a_gate':True}}
 ids=[i for i,(t,g,a,b) in enumerate(selected) if t in covar];groups=group_indices([dk[i] for i in ids]);X=xx[ids];Y=yy[ids];C0=np.asarray([covar[selected[i][0]] for i in ids]);C1=center(C0,groups);X0=center(X,groups);Y0=center(Y,groups)
 # use common log precision and magnitude covariates only, within the same pair blocks.
 bx,_,rx,_=np.linalg.lstsq(C1,X0,rcond=None);by,_,ry,_=np.linalg.lstsq(C1,Y0,rcond=None);assert rx==ry==3
 X1=X0-C1@bx;Y1=Y0-C1@by
 out['cdpp_covariate_adjusted_descriptive']={'exact_product_and_valid_covariate_rows':len(ids),'within_detector_pair_correlation_before_covariates':corr(X0,Y0),'within_detector_pair_correlation_after_common_covariates':corr(X1,Y1),'rank':int(rx)}
 return out
out={'scope':plan['scope'],'plan_sha256':H((here/'PLAN.json').read_bytes()),'reference_roster':10000,'complete_scoped_pairs':len(rows),'unscoped_roster':10000-len(rows),'exact_CDPP_product_pairs':exact,'positive_CDPP_and_Tmag_pairs':good,'A_vs_B_blind_SDE':summarize('B_blindSDE'),'A_vs_selected_B_fixed_contrast':summarize('B_fixedWeightedContrast'),'certified_nulls':0,'FAP':None,'FPP':None,'NFPP':None,'protected_access':False,'new_photometry':0}
print(json.dumps(out,indent=2,sort_keys=True,allow_nan=False))
