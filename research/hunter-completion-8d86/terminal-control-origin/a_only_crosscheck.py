"""Cross-check every prior covered event with the independently observed A-sector catalogue ephemerides."""
import json,hashlib,sys,ast,math,zipfile,collections,struct
from pathlib import Path
import numpy as np
p=Path(sys.argv[1]);H=lambda b:hashlib.sha256(b).hexdigest();d=p/'terminal-control-origin'
prior=(d/'RESULT.json').read_bytes();assert H(prior)=='14e7146f4b6a3522f989850806973fa9e0ac9ea8a17127f4b748f1d48cfb3f74'
plan=(d/'PLAN.json').read_bytes();assert H(plan)=='2b60a318aaf32fab39a276fa5cf76b3d73fbf0b9d879a52ad409e867f85f1f72'
old=json.loads(prior);P=json.loads(plan)
official=(p/'dvr-metadata/SPOC_DVR_RESULT.json').read_bytes();assert H(official)=='3b378828ab1a34d881fde166b70c8284c942e62f99bcd3badb72854ca74fded3'
O=json.loads(official);pairs={(x['tic'],x['pass'],x['lane'],x['rank']):x for x in old['rows']}
assert len(pairs)==95
audit=d/'audit.py';assert H(audit.read_bytes())=='bb9e4893bd4ea93bd805207272d3e40404e5bab1f9a3e35316cabc1c1c080bf3'
prefix=audit.read_text();prefix=prefix[:prefix.index('  for row in [v for v in plan[\'rows\'] if v[\'tic\']==tic]:')]
suffix="""
  A=next(x for x in r['verifiedProducts'] if x['lane']=='FITS_A')
  ae=[x for x in O['events'] if x['tic']==str(tic) and x['sector']==A['sector']]
  assert len(ae)==(1 if tic==231717326 else 3)
  for row in [v for v in plan['rows'] if v['tic']==tic]:
   key=(tic,row['pass'],row['lane'],row['rank']);rec=pairs[key];B=pp[row['pass']];bt=B[0];assert identity(B)==rec['B_prepared_sha256']
   P0,E,h0,_=row['clock_P_E_H_depthPpm'];known=[]
   for ev in ae:
    f=ev['fit'];per=f['orbitalPeriodDays']['value'];epoch=f['transitEpochBtjd']['value'];half=f['transitDurationHours']['value']/48;sig_h=f['transitDurationHours']['uncertainty']/48
    pe=f['orbitalPeriodDays']['uncertainty'];ee=f['transitEpochBtjd']['uncertainty']
    assert all(math.isfinite(v) and v>=0 for v in [pe,ee,sig_h])
    n=np.rint((bt-epoch)/per);delta=abs(bt-epoch-per*n);err=ee+abs(n)*pe
    assert np.max(err+half+sig_h)<per/2
    nom=delta<=half;certain=delta+err<=max(half-sig_h,0);possible=delta<=half+sig_h+err
    assert np.all(~certain|nom) and np.all(~nom|possible)
    known.append((ev['tce'],nom,certain,possible))
   phase_rows=[]
   for pr in rec['phase_receipts']:
    phase=pr['phase'];u=(bt-(E+phase*P0))/P0;cy=np.floor(u+.5);within=(u-cy>=-h0/(48*P0))&(u-cy<h0/(48*P0))
    events=[]
    for e in pr['events']:
     sel=within&(cy==e['cycle']);assert int(sel.sum())==e['retained_rows']
     a=[]
     for i,nom,cert,poss in known:
      a.append({'A_TCE':i,'nominal_rows':int((sel&nom).sum()),'certain_under_parameter_box_rows':int((sel&cert).sum()),'possible_under_parameter_box_rows':int((sel&poss).sum())})
     evs={x['A_TCE']:x for x in a}
     # Union counts for descriptive comparison, not probabilistic bounds.
     union=[np.logical_or.reduce([k[j] for k in known])for j in (1,2,3)]
     events.append({'cycle':e['cycle'],'hit':e['hit'],'center_btjd':e['center_btjd'],'retained_rows':e['retained_rows'],'A_catalog_nominal_union':int((sel&union[0]).sum()),'A_catalog_certain_union':int((sel&union[1]).sum()),'A_catalog_possible_union':int((sel&union[2]).sum()),'B_catalog_nominal_union':e['known_union_overlap_rows'],'A_individual':a})
    phase_rows.append({'phase':phase,'events':events})
   out.append({'tic':tic,'pass':row['pass'],'lane':row['lane'],'rank':row['rank'],'seal_sha256':row['seal_sha256'],'A_catalog_source_sector':A['sector'],'B_prepared_sha256':rec['B_prepared_sha256'],'phases':phase_rows})
assert len(out)==95
s=[]
for role in ('PRIMARY','CONTROL'):
 for hit in (False,True):
  a=[e for r in out for ph in r['phases'] if (ph['phase']==0)==(role=='PRIMARY') for e in ph['events'] if e['hit']==hit]
  s.append({'role':role,'hit':hit,'event_instances':len(a),'A_nominal_overlap_any':sum(e['A_catalog_nominal_union']>0 for e in a),'A_certain_box_overlap_any':sum(e['A_catalog_certain_union']>0 for e in a),'A_possible_box_overlap_any':sum(e['A_catalog_possible_union']>0 for e in a),'A_nominal_half_or_more':sum(e['A_catalog_nominal_union']*2>=e['retained_rows'] for e in a),'B_nominal_overlap_any':sum(e['B_catalog_nominal_union']>0 for e in a),'both_A_and_B_nominal_overlap':sum(e['A_catalog_nominal_union']>0 and e['B_catalog_nominal_union']>0 for e in a)})
print(json.dumps({'scope':'A_ONLY_PREEXISTING_OFFICIAL_TIMING_CATALOG_OVERLAP_NOT_VALIDATION_OR_CAUSAL_EXCLUSION','extension_plan_sha256':H((d/'A_ONLY_EXTENSION_PLAN.json').read_bytes()),'summary':s,'rows':out,'FAP':None,'FPP':None,'NFPP':None,'protected_access':False,'new_photometry':0},sort_keys=True,allow_nan=False,separators=(',',':')))
"""
scope={'__name__':'__main__','O':O,'pairs':pairs};exec(compile(prefix+suffix,'reuse_exact_B_input_only_no_flux_refit','exec'),scope)
