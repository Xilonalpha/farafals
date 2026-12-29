"""Audit phase-control design comparability using conserved real B-window receipts."""
from pathlib import Path
import collections as C,hashlib,json,math,sys
H=lambda b:hashlib.sha256(b).hexdigest()
here=Path(__file__).parent;plan=json.loads((here/'PLAN.json').read_text())
raw=Path(sys.argv[1]).read_bytes();araw=Path(sys.argv[2]).read_bytes();assert H(raw)==plan['source_sha256'] and H(araw)==plan['known_A_only_source_sha256']
a=json.loads(raw);b=json.loads(araw);assert len(a['rows'])==len(b['rows'])==95
def key(r):return tuple(r[x] for x in ('tic','pass','lane','rank','seal_sha256'))
bs={key(r):r for r in b['rows']};assert len(bs)==95
def sig(p,extended):
 ev=p['events'];assert p['covered']==len(ev) and p['hits']==sum(x['hit'] for x in ev)
 if extended:return sorted((x['retained_rows'],x['raw_window_rows'],x['raw_flagged_rows']) for x in ev)
 return sorted(x['retained_rows'] for x in ev)
out={'scope':plan['scope'],'plan_sha256':H((here/'PLAN.json').read_bytes()),'routes':95,'controls':285,'groups':{},'route_match_histograms':{},'FAP':None,'FPP':None,'NFPP':None,'protected_access':False,'new_photometry':0}
views=C.defaultdict(list);count=0
for r in a['rows']:
 z=bs.pop(key(r));assert z['B_prepared_sha256']==r['B_prepared_sha256']
 pp=r['phase_receipts'];qq=z['phases'];assert [x['phase'] for x in pp]==[x['phase'] for x in qq]==[0,.25,.5,.75]
 for p,q in zip(pp,qq,strict=True):
  assert len(p['events'])==len(q['events'])
  for e,f in zip(p['events'],q['events'],strict=True):
   for k in ('center_btjd','cycle','hit','retained_rows'):assert e[k]==f[k]
 primary=pp[0];primary_q=qq[0];prim_possible=sum(x['A_catalog_possible_union']>0 for x in primary_q['events'])
 rr=[]
 for p,q in zip(pp[1:],qq[1:],strict=True):
  same_n=p['covered']==primary['covered'];same_rows=sig(p,False)==sig(primary,False);same_raw=sig(p,True)==sig(primary,True)
  assert not same_raw or same_rows;assert not same_rows or same_n
  p_possible=sum(x['A_catalog_possible_union']>0 for x in q['events'])
  x={'phase':p['phase'],'control_covered':p['covered'],'primary_covered':primary['covered'],'control_hits':p['hits'],'primary_hits':primary['hits'],'same_covered_count':same_n,'same_retained_count_multiset':same_rows,'same_retained_raw_flagged_multiset':same_raw,'control_possible_overlap_events':p_possible,'primary_possible_overlap_events':prim_possible,'control_no_possible_known_overlap':p_possible==0,'same_count_and_control_clean':same_n and p_possible==0,'same_rows_and_control_clean':same_rows and p_possible==0,'same_raw_and_both_clean':same_raw and p_possible==0 and prim_possible==0}
  rr.append(x)
 views['all'].append(rr);views[r['lane']].append(rr);count+=len(rr)
assert not bs and count==285
names=('same_covered_count','same_retained_count_multiset','same_retained_raw_flagged_multiset','control_no_possible_known_overlap','same_count_and_control_clean','same_rows_and_control_clean','same_raw_and_both_clean')
for label,rows in views.items():
 flat=[x for r in rows for x in r];out['groups'][label]={'routes':len(rows),'controls':len(flat),'controls_no_coverage':sum(x['control_covered']==0 for x in flat),'counts':{k:sum(x[k] for x in flat) for k in names},'control_hit_instances':sum(x['control_hits']>0 for x in flat),'hit_instances_among_equal_count':sum(x['control_hits']>0 and x['same_covered_count'] for x in flat),'hit_instances_among_equal_raw':sum(x['control_hits']>0 and x['same_retained_raw_flagged_multiset'] for x in flat),'covered_count_difference_histogram':dict(sorted(C.Counter(x['control_covered']-x['primary_covered'] for x in flat).items()))}
 out['route_match_histograms'][label]={k:dict(sorted(C.Counter(sum(x[k] for x in r) for r in rows).items())) for k in names}
print(json.dumps(out,indent=2,sort_keys=True,allow_nan=False))
