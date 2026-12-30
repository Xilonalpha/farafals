"""Whole published paper tables; arithmetic reproduction only, no Hunter or protected datasets."""
from pathlib import Path
from decimal import Decimal as D,getcontext
import hashlib,json,re,collections,statistics,sqlite3
getcontext().prec=130
P=Path(__file__).parent
H=lambda b:hashlib.sha256(b).hexdigest()
pins={2:'593f738b7d666e2fa8df43e2599e2832f400094e520749924bea3180b508dc2d',3:'f2d79ccf28e8cb5413f5d9a58fa7e7f1ba1e4072a34464e771a7e7dc4ca73c3c',4:'1cdd9ef0369b4e5ed018ee3cab2254bacdb0ee004c47b6af094bb858bfa02033',8:'20e7e79816e88db71ee8e33276b9c933692f2242afd9e6a3d55e41d22d3c48a0'}
def table(n):
 b=(P/f'table{n}.txt').read_bytes();assert H(b)==pins[n]
 ls=b.decode('ascii').splitlines();defs=[]
 for l in ls:
  m=re.match(r'^\s*(\d+)-\s*(\d+)\s+(\S+)\s+\S+\s+(\S+)',l)
  if m:defs.append((int(m[1])-1,int(m[2]),m[4]))
 assert len({k for _,_,k in defs})==len(defs)
 rows=[{k:l[a:z].strip()for a,z,k in defs}for l in ls if l.startswith('TOI-')]
 assert len(rows)==len({r['TOI']for r in rows})
 return {r['TOI']:r for r in rows}
s=table(8);t3=table(3);t4=table(4);t2=table(2);ref=t3|t4
assert len(s)==len(ref)==80 and len(t3)==64 and len(t4)==16 and s.keys()==ref.keys() and t3.keys().isdisjoint(t4)
assert len(t2)==68 and set(t2)=={k for k,r in s.items()if r['HasCC']=='1'}
N=['NEB','NEBx2P','NTP'];PSET=['TP','PTP','DTP'];B=['BTP','BEB','BEBx2P'];S=['STP','SEB','SEBx2P'];T=['EB','EBx2P','PEB','PEBx2P','DEB','DEBx2P'];ALL=PSET+N+B+S+T;F=N+B+S+T
assert len(ALL)==18 and len(set(ALL))==18
def val(x):return D(x) if x else D(0)
# Literal decimal rounding, not posterior uncertainty; 1e-99 is retained as a printed placeholder.
def bounds(x):
 if not x:return (D(0),D(0))
 v=D(x);e=D(10)**v.as_tuple().exponent/2
 return max(D(0),v-e),min(D(1),v+e)
def sumv(r,a,tag):return sum(val(r[k+tag])for k in a)
def interval(r,a,tag):
 b=[bounds(r[k+tag])for k in a]
 return sum(l for l,h in b),sum(h for l,h in b)
def intersect(a,b):return max(a[0],b[0])<=min(a[1],b[1])
def threshold(a,t):
 return 'above' if a[0]>=t else 'below' if a[1]<t else 'ambiguous'
def conv(x):return str(x.normalize()) if isinstance(x,D) else x
counts=collections.Counter();deltas={k:[]for k in ['bound_secondary','background','nearby','target_EB','FPP']};rows_out=[];imaging_affected=[]
threshold_fp=D('0.015');threshold_nf=D('0.001');db=sqlite3.connect(':memory:');db.execute('create table probs(toi text,arm text,scenario text,value text,primary key(toi,arm,scenario))')
for k,r in s.items():
 assert r['HasCC']==ref[k]['HasCC'];cc=r['HasCC']=='1'
 for tag in ('withCC','noCC'):
  vals=[r[name+tag]for name in ALL]
  if tag=='noCC' and not cc:
   assert not any(vals);counts['noCC_arm_not_run']+=1;continue
  assert all(r[j+tag] for j in ALL if j not in N)
  assert all(D(0)<=val(x)<=D(1)for x in vals)
  counts['evaluated_scenario_cells']+=sum(bool(x)for x in vals)
  counts['blank_scenario_cells']+=sum(not x for x in vals)
  counts['printed_1e-99_cells']+=sum(x!='' and val(x)==D('1e-99')for x in vals)
  total=sumv(r,ALL,tag);iv=interval(r,ALL,tag)
  counts['normalization_consistent_rounding']+=iv[0]<=1<=iv[1]
  counts['arm_count']+=1
  fp=sumv(r,F,tag);nf=sumv(r,N,tag);assert D(0)<=nf<=fp
  # Complement with rounded TP/PTP/DTP values, to illustrate loss of significance.
  comp=1-sumv(r,PSET,tag)
  counts['naive_complement_nonpositive_with_positive_fp']+=comp<=0 and fp>0
  counts['naive_complement_abs_error_gt_fp']+=abs(comp-fp)>fp
  fref=ref[k]['FPP' if tag=='withCC'else'FPPnoCC']
  assert fref
  counts['reported_FPP_comparisons']+=1
  counts['reported_FPP_rounding_overlap']+=intersect(interval(r,F,tag),bounds(fref))
  if tag=='withCC' and k in t3:
   nr=t3[k]['NFPP'];assert nr
   counts['reported_NFPP_comparisons']+=1
   counts['reported_NFPP_rounding_overlap']+=intersect(interval(r,N,tag),bounds(nr))
  counts['FPP_'+tag+'_'+threshold(interval(r,F,tag),threshold_fp)]+=1
  counts['NFPP_'+tag+'_'+threshold(interval(r,N,tag),threshold_nf)]+=1
  db.executemany('insert into probs values (?,?,?,?)',[(k,tag,j,r[j+tag])for j in ALL if r[j+tag]])
  rows_out.append((k,tag,fp,nf,total))
 if cc:
  assert (t2[k]['New']=='True')==(k in t3)
  if k in t3:assert t2[k]['TIC']==t3[k]['TIC']
  if k in t4:assert t2[k]['CC-Dep']==t4[k]['CC-Dep']
  fpn=sumv(r,F,'noCC');fpw=sumv(r,F,'withCC')
  reported=t2[k]['CC-Dep']=='Y'
  counts['published_CC_dependent']+=reported
  counts['scenario_sum_CC_dependent']+=fpn>=threshold_fp
  counts['CC_dependency_point_agree']+=(fpn>=threshold_fp)==reported
  counts['CC_dependency_interval_definite_agree']+=(threshold(interval(r,F,'noCC'),threshold_fp)==('above'if reported else'below'))
  if reported:
   imaging_affected.append(k)
   for label,group in [('bound_secondary',S),('background',B),('nearby',N),('target_EB',T),('FPP',F)]:
    deltas[label].append(sumv(r,group,'noCC')-sumv(r,group,'withCC'))
  # Renormalized odds comparison: no claim to infer evidence ratios uniquely.
  for u in (S,B,N,T):
   counts['paired_group_odds_change_comparisons']+=1
   a=sumv(r,u,'withCC');b=sumv(r,u,'noCC');tpw=sumv(r,PSET,'withCC');tpn=sumv(r,PSET,'noCC')
   counts['paired_group_odds_imaging_increased']+=a*tpn>b*tpw
# Independent relational grouping and decimal aggregation, no machine float cancellation.
for k,tag,f,n,t in rows_out:
 z=dict(db.execute('select scenario,value from probs where toi=? and arm=?',(k,tag)))
 assert sum(D(x)for x in z.values())==t
 assert sum(D(v)for j,v in z.items()if j not in PSET)==f
 assert sum(D(v)for j,v in z.items()if j in N)==n
counts['independent_sqlite_decimal_arm_checks']=len(rows_out)
assert len(imaging_affected)==49
ds={k:sum(v)for k,v in deltas.items()}
assert sum(ds[k]for k in ds if k!='FPP')==ds['FPP']
armtext='\n'.join(sorted('\t'.join([k,tag,*[format(x.normalize(),'f') for x in (f,n,t)]])for k,tag,f,n,t in rows_out))+'\n'
# Explicitly disclose the one external reported-vs-scenario discrepancy, without any protected association.
missing_nfpp=[r for k,r in s.items() if k in t3 and not intersect(interval(r,N,'withCC'),bounds(t3[k]['NFPP']))]
assert len(missing_nfpp)==1 and all(val(missing_nfpp[0][j+'withCC'])==D('1e-99') for j in N)
out={'arm_values_sha256':H(armtext.encode()),'nfpp_reporting_discrepancy_all_three_scenario_cells_printed_1e_99':True,'source':'https://doi.org/10.3847/1538-3881/aea4aa','table_sha256':pins,'new_planets':len(t3),'previously_published':len(t4),'public_paired_imaging':len(t2),'counts':dict(counts),'paired_published_49_combined_probability_mass_changes':{k:conv(v)for k,v in ds.items()},'paired_49_secondary_bound_share':float(ds['bound_secondary']/ds['FPP']),'paired_49_background_plus_nearby_share':float((ds['background']+ds['nearby'])/ds['FPP']),'min_max_normalization_nominal':[conv(min(r[4]for r in rows_out)),conv(max(r[4]for r in rows_out))],'rounded_table_not_seed_level_evidence':True,'posterior_probabilities_external_model_not_truth':True,'protected_access':False,'photometry_access':False,'FAP':None,'FPP':None,'NFPP':None}
print(json.dumps(out,sort_keys=True,indent=2))
