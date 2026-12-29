"""Run only AFTER blind nominations sealed. Reference association not detection."""
import json,csv,math
ref=json.load(open('koi.json')); a=[l.strip().split('\t') for l in open('nominees.tsv')];
with open('matched-A.tsv','w') as f:
 w=csv.writer(f,delimiter='\t',lineterminator='\n');w.writerow(['kic','planet','lane','matchP','matchT0','matchDur','matchDepthPpm','nominalMaxPhaseErrorHours','referencePeriod','referenceEpochBTJD','referenceDurHours'])
 for r in ref:
  cand=[x for x in a if int(x[0])==r['kepid']]; p0=r['koi_period'];t0=r['koi_time0bk']-2167;dur=r['koi_duration'];
  for x in cand:
   if abs(float(x[8])/p0-1)<=.01:
    p=float(x[8]);t=float(x[9]);tmin=float(x[3]);tmax=float(x[4]);n0=math.ceil((tmin-t0)/p0);n1=math.floor((tmax-t0)/p0); offs=[abs((t0+n*p0-t+p/2)%p-p/2)*24 for n in range(n0,n1+1)];
    if max(offs)<=dur/2:w.writerow([r['kepid'],r['kepler_name'],x[1],p,t,x[10],x[11],max(offs),p0,t0,dur])
