"""Brute-force vectorized cross-check on all pairs, no sorted period pruning."""
from pathlib import Path
import numpy as np,csv,json,math,hashlib
P=Path(__file__).parent;R=P.parent;A=R/'public-astrometry-position';T=R/'public-tps-adjudication'
r=json.loads((P/'RESULT.json').read_bytes())
def rows(b):return csv.DictReader(x for x in b.decode('utf-8-sig').splitlines() if x.strip() and not x.startswith('#'))
def checked(p,k):
 b=p.read_bytes();assert hashlib.sha256(b).hexdigest()==r['source_hashes'][k];return b
cdpp={s:{int(x['ticid'])for x in rows(checked(R/f'CDPP-S{s}.csv','CDPP'+str(s)))}for s in (31,32,33,34,105,106,107,108,109)}
f={s:set()for s in cdpp}
for a in range(31,35):
 for b in range(105,110):
  h=cdpp[a]&cdpp[b];f[a].update(h);f[b].update(h)
total=0
for s in sorted(cdpp):
 raw=list(rows(checked(T/f'TCE-S{s}.csv','TCE'+str(s))))
 for p in ('tce','tcet'):
  v=[]
  for x in raw:
   if x['sectors']!=f's{s:04d}':continue
   try:
    # Parse printed-digit ULPs independently, including exponential notation.
    def ulp(k):
     z=x[k].lower();a,_,e=z.partition('e');return 10.**(int(e or '0')-len(a.partition('.')[2]))
    per,ep,full,dur=[float(x[p+k])for k in('_period','_time0bt','_time0','_duration')]
    tol=(ulp(p+'_time0')+ulp(p+'_time0bt'))/2+1e-8
    if all(math.isfinite(z)for z in(per,ep,full,dur)) and min(per,ep,dur)>0 and abs(full-ep-2457000)<=tol:
     v.append((int(x['ticid']),per,ep,dur/24))
   except (ValueError,TypeError):pass
  expect=r['sectors'][p][str(s)];assert len(v)==expect['valid_events']
  t=np.array([x[0]for x in v],dtype=np.int64);per,ep,dur=np.array([x[1:]for x in v]).T;frame=np.isin(t,np.array(sorted(f[s]),dtype=np.int64))
  den=period=match=0
  for i in range(len(t)):
   j=slice(i+1,None);ok=(t[i]!=t[j])&(frame[i]|frame[j]);den+=int(ok.sum())
   ok&=(np.maximum(per[i],per[j])<=1.01*np.minimum(per[i],per[j]));period+=int(ok.sum())
   dt=ep[j]-ep[i];a=abs(dt-np.rint(dt/per[i])*per[i]);b=abs(dt-np.rint(dt/per[j])*per[j]);w=(dur[i]+dur[j])/2
   match+=int((ok&(a<=w)&(b<=w)).sum())
  assert den==expect['distinct_TIC_candidate_event_pairs'] and period==sum(expect['period_only_or_both_by_detector'].values()) and match==sum(expect['period_and_phase_by_detector'].values()),(s,p,den,period,match)
  total+=1
print(json.dumps({'verified_sector_fit_combinations':total,'independent_brute_force_vectorized_parity':True,'result_sha256':hashlib.sha256((P/'RESULT.json').read_bytes()).hexdigest()},sort_keys=True,indent=2))
