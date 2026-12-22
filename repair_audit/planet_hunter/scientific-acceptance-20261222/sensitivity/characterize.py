"""Reproduce the finite descriptive sensitivity assessment without rerunning FITS.
Requires SciPy only for exact Clopper-Pearson binomial interval endpoints."""
from pathlib import Path
import csv, sys, collections, math
from scipy.stats import beta
repo=Path(sys.argv[1]); out=Path(sys.argv[2])
root=repo/'repair_audit/planet_hunter/independent-astropy-grid-20261222'
def tsv(p):
 return list(csv.DictReader(p.open(),delimiter='\t'))
def interval(k,n):
 z=1.959963984540054;p=k/n; den=1+z*z/n;c=(p+z*z/(2*n))/den; h=z*math.sqrt(p*(1-p)/n+z*z/4/n/n)/den
 return max(0,c-h),min(1,c+h),0 if k==0 else float(beta.ppf(.025,k,n-k+1)),1 if k==n else float(beta.ppf(.975,k+1,n-k))
def write(path,rows):
 with path.open('w') as f:
  w=csv.writer(f,delimiter='\t',lineterminator='\n');w.writerows(rows)
intervals=[['scope','stratum','method','endpoint','count','n','wilson95_low','wilson95_high','CP95_low','CP95_high']]
def add(scope,stratum,method,endpoint,k,n):
 if n: intervals.append([scope,stratum,method,endpoint,k,n,*interval(k,n)])
 for row in intervals[-1:]: pass
detail=[['scope','name','tic','class','reference_period_d','reference_depth_ppm','method','fit_period_d','fitted_duration_h','fitted_depth_ppm','direct_period_match','Bcovered','Bsupport','Bcontrol','B_repeat','both_morphology_and_third_alias','B_repeat_morph_and_direct_or_EB']]
group=collections.defaultdict(list)
for d in [root/'fresh',root/'weak']:
 M={r['tic']:r for r in tsv(d/'manifest.tsv')}
 S={r['tic']:r for r in tsv(d/'selection.tsv')}
 N={(r['tic'],r['method']):r for r in tsv(d/'nominees.tsv')}
 H={tuple(r[:2]):r for r in map(lambda x:x.split('\t'),(d/'heldout-alias.tsv').read_text().splitlines())}
 for tic,r in M.items():
  for meth in ['KOTLIN','JNI_SHORTLIST','FIXED_DUR_SHORTLIST','FIXED_DUR_FULL']:
   a=N[tic,meth];h=H[tic,meth]
   match=abs(float(a['period'])/float(r['reference_period'])-1)<.01
   repeat=h[6]=='true';morph=h[11:13]==['true','true'] and h[13]=='false'
   eb=r['class'].startswith('EB')
   depth=S[tic]['depth_ppm']
   # Catalogue depth is evaluation data only; wrong peak fitted duration is not true duration.
   detail.append([d.name,r['name'],tic,r['class'],r['reference_period'],depth,meth,a['period'],float(a['duration_days'])*24,float(a['depth'])*1e6,int(match),h[3],h[4],h[5],int(repeat),int(morph),int(repeat and morph and (eb or match))])
   row=[match,repeat and (eb or match),repeat and morph and (eb or match)]
   group[(r['class'],meth)].append(row)
   group[('EB_ALL' if eb else 'PLANET_ALL',meth)].append(row)
for (st,method),rows in sorted(group.items()):
 for i,endpoint in enumerate(('direct_period_match','fixed_B_repeat','fixed_B_repeat_morphology_alias')):
  if st.startswith('EB') and i==0: continue
  add('fresh_disjoint',st,method,endpoint,sum(x[i] for x in rows),len(rows))
for method,kp,kb,kf in [('bc8c35e',5,4,2),('9e9fc24',4,3,2),('bee2ae0_current_standard',5,4,3)]:
 for endpoint,k in [('direct_period_match',kp),('fixed_B_repeat',kb),('all_numeric_including_A_gate',kf)]:
  add('historical_paired','PLANET_ALL',method,endpoint,k,19)
 add('historical_paired','EB_ALL',method,'all_numeric_including_A_gate',0,2)
add('historical_paired','WEAK','bee2ae0_current_standard','all_numeric_including_A_gate',0,5)
# Additional cohort exposes independent sub-day discovery in diagnostic bands, not production rate.
root2=repo/'repair_audit/planet_hunter/individual-noise-20261222'
M={r['tic']:r for r in tsv(root2/'cohort/selection.tsv')}
G=collections.defaultdict(list)
for r in tsv(root2/'new-gates.tsv'):
 if r['searchTrend']=='ORIGINAL':G[r['tic']].append(r)
for stratum in ('SHORT','STANDARD','EB_DETACHED','EB_OTHER'):
 units=[]
 for tic,r in M.items():
  if r['stratum']!=stratum:continue
  eb=stratum.startswith('EB')
  matched=[x for x in G[tic] if eb or abs(float(x['period'])/float(r['referencePeriod'])-1)<.01]
  units.append([bool(matched),any(x['Aqualified']=='true' for x in matched),any(x['fullNumeric']=='true' for x in matched)])
 for i,endpoint in enumerate(('direct_period_match_any_band','A_qualified_match_any_band','full_numeric_match_any_band')):
  if stratum.startswith('EB') and i==0:continue
  add('additional_12_diagnostic_bands',stratum,'ORIGINAL_TREND',endpoint,sum(x[i] for x in units),len(units))
write(out/'observed-detail.tsv',detail)
write(out/'observed-intervals.tsv',intervals)
for n in range(1,1000):
 if max((interval(k,n)[3]-interval(k,n)[2])/2 for k in range(n+1))<=.1:
  print('CP 95% maximum halfwidth <=0.10 all k requires n=',n);break
print('observed rows',len(detail)-1,'interval rows',len(intervals)-1)
