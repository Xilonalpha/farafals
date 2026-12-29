import json, pathlib, hashlib, struct, math
import numpy as np
D=pathlib.Path(__file__).resolve().parent; ROOT=D.parent.parent
p=json.loads((D/'PLAN.json').read_text()); k=json.loads((D/'KOTLIN.json').read_text()); report=[]
for q,r in zip(p['rows'],k['result'],strict=True):
 assert q['tic']==r['tic']; times=[]
 for s in q['series']:
  b=(ROOT/s['file']).read_bytes(); assert hashlib.sha256(b).hexdigest()==s['sha']; a=np.frombuffer(b,dtype='>f8',offset=4).reshape(-1,3); assert len(a)==struct.unpack('>i',b[:4])[0]; times.extend(a[:,0])
 t=np.array(times); assert t[0]==r['start'] and t[-1]==r['end'] and len(t)==r['cadences']; matches=0; early=0
 for s,v in zip(q['sources'],r['tce'],strict=True):
  x=json.loads((ROOT/s['file']).read_bytes())['DV Data Header']; assert x['TICID']==q['tic'] and x['TIMESYS']=='TDB' and x['BJDREFI']==2457000 and x['BJDREFF']==0 and x['SIMDATA']=='0'; e=[x['TPERIOD'],x['TEPOCH'],x['TDUR']]; assert e==[v['period'],v['epoch'],v['duration']]; local=q['geometry']; ll=local[0]>=e[0]; L,S=(local,e) if ll else (e,local); ratio=min([1,2,3],key=lambda j:abs(L[0]/S[0]-j)); diff=abs(L[0]-ratio*S[0])/L[0]; tol=min(.1*S[0],max(2/1440,(L[2]+S[2])/48)); lo=math.ceil((t[0]-L[1])/L[0]); hi=math.floor((t[-1]-L[1])/L[0]); expected=None
  if diff<=.01 and hi>=lo:
   idx=round(((L[1]-S[1])+lo*L[0])/S[0]); errors=[abs((L[1]-S[1])+c*L[0]-(idx+(c-lo)*ratio)*S[0]) for c in range(lo,hi+1)]; err=max(errors); drift=abs(L[0]-ratio*S[0])*((t[-1]-t[0])/L[0]+1)
   if err<=tol and drift<=2*tol:
    lc=(t-L[1])/L[0]; sc=(t-S[1])/S[0]; l=np.rint(lc); ss=np.rint(sc); ok=(abs(lc-l)<=L[2]/(48*L[0]))&(abs(sc-ss)<=S[2]/(48*S[0])); cov=len(np.unique(l[ok]))>=2 and hi-lo+1>=2; expected=(ratio,ll,diff,err,tol,hi-lo+1,cov)
  if expected is None: assert v['match'] is None
  else:
   m=v['match']; assert m and m['ratio']==expected[0] and m['localLonger']==expected[1] and m['events']==expected[5] and m['pairedCoverage']==expected[6]; assert abs(m['periodError']-expected[2])<1e-12 and abs(m['maxPhaseError']-expected[3])<1e-9 and abs(m['allowedPhaseError']-expected[4])<1e-12; matches+=int(expected[6]); early+=int(expected[6] and int(s['label'][7:11])<98)
 for x,v in zip(json.loads((ROOT/q['confirmed']).read_text()),r['confirmed'],strict=True): assert v['frame']==x['pl_tranmid_systemref'] and v['frame']!='BJD-TDB' and v['timing'] is None
 report.append({'tic':q['tic'],'cadences':len(t),'tce_rows':len(r['tce']),'paired_matches':matches,'pre_holdout_tce_matches':early,'confirmed_rows':len(r['confirmed']),'confirmed_with_documented_BJD_TDB':0})
print(json.dumps(report,indent=2)); (D/'RESULT.json').write_text(json.dumps({'scope':p['scope'],'independent_verification':'PASS','rows':report,'fap':None,'protectedAccess':False},indent=2)+'\n')
