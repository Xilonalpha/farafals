import json,math,hashlib,struct
from pathlib import Path
import numpy as np
D=Path(__file__).resolve().parent;ROOT=D.parent.parent; plan=json.loads((D/'PLAN.json').read_text()); ko=json.loads((D/'KOTLIN.json').read_text()); results=[]; metrics={'archived_fields':0,'independent_fields':0,'max_abs_archive':0.,'max_abs_independent':0.}
H=lambda f:hashlib.sha256(f.read_bytes()).hexdigest()
def same(actual,expected,mode):
 assert actual.keys()==expected.keys(),(actual.keys(),expected.keys())
 for k in actual:
  a,b=actual[k],expected[k];assert isinstance(a,(int,float)) and isinstance(b,(int,float));d=abs(a-b)
  assert (a==b if isinstance(a,int) and isinstance(b,int) else math.isclose(a,b,abs_tol=1e-8,rel_tol=1e-10)),(k,a,b,d,mode)
  metrics[mode+'_fields']+=1; tag='max_abs_archive' if mode=='archived' else 'max_abs_independent';metrics[tag]=max(metrics[tag],d)
for i,(q,r) in enumerate(zip(plan['rows'],ko['rows'],strict=True)):
 assert i==r['index']==len(results);f=ROOT/q['input']; assert H(f)==q['input_sha'];a=np.frombuffer(f.read_bytes(),dtype='>f8',offset=4).reshape(-1,3); assert len(a)==struct.unpack('>i',f.read_bytes()[:4])[0];t,y,err=a.T;p,epoch,dur=q['geometry'];dur/=24
 good=abs(t-(epoch+np.floor((t-epoch)/p+.5)*p))>=dur/2; yy=y[good]/np.median(y)-1; yy-=yy.mean();n=len(yy);row=[]
 for nominal,old,actual in zip((p/2,p,p*2),q['expected_sweet'],r['sweet'],strict=True):
  ph=np.fmod(t[good]-epoch+nominal,nominal);effective=ph.max(); ang=2*np.pi*ph/effective;design=np.column_stack([np.sin(ang),np.cos(ang)]);b=np.linalg.lstsq(design,yy,rcond=None)[0];res=yy-design@b;amplitude=np.linalg.norm(b)*1e6;se=np.sqrt(2*(res@res)/(n-2)/n)*1e6
  independent={'nominalPeriodDays':nominal,'effectiveFitPeriodDays':float(effective),'amplitudePpm':float(amplitude),'residualScaleErrorPpm':float(se),'nominalAmplitudeRatioNotCalibrated':float(amplitude/se),'outOfTransitRows':n};same(actual,old,'archived');same(actual,independent,'independent')
  # Counterfactual diagnostic only, evaluated on exactly the same selected phases;
  # no new search, threshold, or inference. Quantifies upstream phase-maximum period choice.
  aa=2*np.pi*ph/nominal;X=np.column_stack([np.sin(aa),np.cos(aa)]);z=np.linalg.lstsq(X,yy,rcond=None)[0];rr=yy-X@z;fixed=np.linalg.norm(z)*1e6;fse=np.sqrt(2*(rr@rr)/(n-2)/n)*1e6
  row.append({'nominalPeriodDays':nominal,'effectivePeriodDays':float(effective),'periodDifferenceMinutes':float((effective-nominal)*1440),'originalRatio':float(amplitude/se),'nominalFixedPeriodRatio':float(fixed/fse),'originalAmplitudePpm':float(amplitude),'nominalFixedPeriodAmplitudePpm':float(fixed),'usedRows':n})
 harm=r['harmonic']; expected=q['expected_harmonic'];
 if expected is not None:
  same(harm,expected,'archived');med=np.median(y);yy=y/med-1;w=1/(err/med)**2;inside=abs(((t-t[0])-(epoch-t[0])+p/2)%p-p/2)<dur/2;wi=w[inside].sum();wo=w[~inside].sum();mi=np.average(yy[inside],weights=w[inside]);mo=np.average(yy[~inside],weights=w[~inside]);ang=2*np.pi*(t-t[0])/p;X=np.column_stack([np.sin(ang),np.cos(ang),np.ones(len(t))]);sw=np.sqrt(w);c=np.linalg.lstsq(X*sw[:,None],yy*sw,rcond=None)[0];box=np.where(inside,mi,mo);sse1=np.sum(w*(yy-box)**2);sse2=np.sum(w*(yy-X@c)**2);independent={'rows':len(t),'inTransitRows':int(inside.sum()),'boxDepthPpm':float((mo-mi)*1e6),'boxConditionalWhiteErrorPpm':float(np.sqrt(1/wi+1/wo)*1e6),'harmonicAmplitudePpm':float(np.linalg.norm(c[:2])*1e6),'harmonicMinusBoxWhiteLogLikelihood':float((sse1-sse2)/2)};same(harm,independent,'independent')
 else:assert harm is None
 results.append({'tic':q['tic'],'sector':q['sector'],'side':q['side'],'periodDays':p,'rows':len(t),'SWEET':row,'harmonic':harm,'harmonic_scope':q['harmonic_scope']})
# Directly bind previous orbital replay to actual preserved worker candidate bytes.
first=plan['rows'][0];f=ROOT/first['review'];assert H(f)==first['review_sha'];diag=json.loads(f.read_text())['diagnostic'];raw=diag['candidateRawJson'];assert hashlib.sha256(raw.encode()).hexdigest()==diag['candidateBytesSha256'];c=json.loads(raw);old=json.loads((D.parent/'catalog-terminal-lane/KOTLIN.json').read_text())['result'][0];assert old['tic']==c['tic'];assert len(c['tceMatches'])==len(old['tce'])==8
for x,y in zip(c['tceMatches'],old['tce'],strict=True):
 m=y['match'];assert x['event']==y['label'] and x['periodDays']==y['period'] and x['epochBtjd']==y['epoch'] and x['durationHours']==y['duration'] and m is not None
 for a,b in [('multiple','ratio'),('localPeriodIsLonger','localLonger'),('relativePeriodError','periodError'),('phaseErrorDays','maxPhaseError'),('phaseToleranceDays','allowedPhaseError'),('predictedLongEvents','events'),('atLeastTwoLongCyclesWithPairedTimingCoverage','pairedCoverage')]:assert x[a]==m[b],(a,x[a],m[b])
sp=c['pixelAndExternalVetting'];assert sp['field']['status']=='UNAVAILABLE_NOT_A_NEGATIVE_CATALOG_CHECK';assert len(sp['pixels'])==2 and all(v['status']=='DOWNLOAD_FAILED' and v['targetPixelSha256'] is None for v in sp['pixels']); assert c['catalogDisposition']=='TCE_REDETECTED' and diag['alertEligible'] is False
summary={'scope':plan['scope'],'metrics':metrics,'source_candidate_sha256':diag['candidateBytesSha256'],'actual_worker_tce_match_rows_verified':8,'actual_candidate_catalog_disposition':c['catalogDisposition'],'actual_candidate_alert_eligible':diag['alertEligible'],'pixel_receipts_unavailable':2,'field_receipt_status':sp['field']['status'],'rows':results,'fap':None,'protectedAccess':False}
(D/'RESULT.json').write_text(json.dumps(summary,indent=2,sort_keys=True)+'\n');print(json.dumps(metrics)); print('candidate 8/8 exact, 2/2 TPF download failed, field unavailable');for_print=[(v['tic'],v['sector'],v['periodDays'],[round(z['originalRatio'],4) for z in v['SWEET']],[round(z['nominalFixedPeriodRatio'],4) for z in v['SWEET']],v['harmonic']['harmonicMinusBoxWhiteLogLikelihood'] if v['harmonic'] else None) for v in results];print(*for_print,sep='\n')
