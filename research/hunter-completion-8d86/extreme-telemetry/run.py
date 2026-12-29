"""Reconstruct fixed extrema and inspect measured FITS telemetry, without classification."""
import hashlib,json,math,struct,sys
from pathlib import Path
import numpy as np
H=lambda b:hashlib.sha256(b).hexdigest()
here=Path(__file__).resolve().parent;base=here.parent.parent
pr=(here/'PLAN.json').read_bytes();assert H(pr)=='38fdf00c70a64a83ae8eccd71b29b411dd95cc87280a1ef89fe0e8e970c80f5e';p=json.loads(pr)
ref=(here.parent/'empirical-block-generator/RESULT.json').read_bytes();assert H(ref)==p['previous_result_sha256'];prior=json.loads(ref)
sys.path.insert(0,str(here.parent/'cbv-conditional-pilot'))
from check_cbv_predictive import hdus,table,cf_checks
from verify_cbv_alignment import verify
def finite(x):return float(x) if math.isfinite(float(x)) else None
def bounds(t):
 n=len(t);starts=np.r_[0,np.flatnonzero(np.diff(t)>p['gap_max_cadences']*p['cadence_seconds']/86400)+1];ends=np.r_[starts[1:],n]
 rem=np.empty(n,dtype=int);begin=np.empty(n,dtype=int)
 for l,r in zip(starts,ends,strict=True):rem[l:r]=r-np.arange(l,r);begin[l:r]=l
 return rem,begin
def stats(v):
 if len(v)==0 or not np.isfinite(v).all():return None
 return dict(mean=float(v.mean()),median=float(np.median(v)),min=float(v.min()),max=float(v.max()),range=float(np.ptp(v)))
out=[];events=[]
for inp in p['inputs']:
 sec=inp['sector'];sha=inp['fits_sha256'];root=base/'public-terminal-audit/actual-52339825259/terminal-output/custody';path=root/'fits'/(sha+'.fits')
 raw,hh=hdus(path,sha);h=hh[1][0];primary=hh[0][0]
 assert primary['TICID']==str(inp['tic']) and primary['SECTOR']==str(sec) and primary['SIMDATA']=='F' and h['TIMESYS']=='TDB' and float(h['BJDREFI'])==2457000 and float(h.get('BJDREFF','0'))==0
 tab=table(raw,h,hh[1][1]);assert all(f in tab.dtype.names for f in p['columns'])
 cfit=[];units={}
 for col in p['columns']:
  j=next(j for j in range(1,int(h['TFIELDS'])+1) if h['TTYPE'+str(j)]==col);fmt=h['TFORM'+str(j)];ctype,typ={'D':(82,np.float64),'E':(42,np.float32),'J':(31,np.int32)}[fmt];cfit.append((j,col,ctype,typ));units[col]=h.get('TUNIT'+str(j))
 counts=verify(path,tab,cfit);cf=cf_checks(path);assert [None if x[1]==0 else x[1]==1 for x in cf]==[x[3] for x in hh]
 assert hh[0][3] is True and hh[1][3] is True
 mask=(tab['QUALITY']==0)&np.isfinite(tab['TIME'])&np.isfinite(tab['PDCSAP_FLUX'])&np.isfinite(tab['PDCSAP_FLUX_ERR'])&(tab['PDCSAP_FLUX_ERR']>0);original_indices=np.flatnonzero(mask);a=tab[mask];t=a['TIME'].astype(float);f=a['PDCSAP_FLUX'].astype(float);err=a['PDCSAP_FLUX_ERR'].astype(float)
 b=(here.parent/'mono-screen-lane'/inp['filename']).read_bytes();assert H(b)==inp['input_sha256'];n=struct.unpack('>i',b[:4])[0];m=np.frombuffer(b,dtype='>f8',offset=4).reshape(n,3)
 assert np.array_equal(m,np.column_stack([t,f,err])) and np.all(np.diff(a['CADENCENO'])>0)
 cut=inp['train_rows'];train_median=inp['train_median'];assert float(np.median(f[:cut]))==train_median
 z=(f-train_median)/err;za=z[:cut];zb=z[cut:];ta=t[:cut];tb=t[cut:];a_rem,a_begin=bounds(ta);b_rem,b_begin=bounds(tb)
 trained=next(x for x in prior['results'] if x['sector']==sec and x['L']==1)
 out.append(dict(tic=inp['tic'],sector=sec,sha256=sha,original_rows=len(tab),valid_rows=len(t),columns_checked=counts,units=units,cfitsio_hdu_checksums=cf,independent_hdu_checksums=[x[3] for x in hh],accepted_byte_identical=True,train_rows=cut,holdout_rows=len(tb)))
 telemetry=['SAP_BKG','SAP_BKG_ERR','MOM_CENTR1','MOM_CENTR1_ERR','MOM_CENTR2','MOM_CENTR2_ERR','POS_CORR1','POS_CORR2','PDCSAP_FLUX_ERR','SAP_FLUX_ERR']
 # Window-level descriptive ranks compare only all-finite, equal-duration training windows.
 for j,N in enumerate(p['durations_cadences']):
  ia=np.flatnonzero(a_rem>=N);ib=np.flatnonzero(b_rem>=N);sums=np.r_[0.,np.cumsum(zb)];v=(sums[ib+N]-sums[ib])/math.sqrt(N)
  assert len(v)==trained['window_counts'][str(N)]
  training={}
  for col in telemetry:
   a0=a[col][:cut].astype(float);ww=np.lib.stride_tricks.sliding_window_view(a0,N)[ia];ok=np.isfinite(ww).all(axis=1);ww=ww[ok]
   if len(ww)==0:training[col]=None;continue
   med=np.median(ww,axis=1);sp=np.ptp(ww,axis=1);center=float(np.median(med));training[col]=(med,sp,center)
  for sign,ind in [('negative',int(np.argmin(v))),('positive',int(np.argmax(v)))]:
   l=int(ib[ind]);r=l+N;score=float(v[ind]);direct=float(zb[l:r].sum()/math.sqrt(N))
   assert math.isclose(score,direct,rel_tol=1e-10,abs_tol=1e-10)
   expect=trained['observed']['maxima']['per_duration'][j][0 if sign=='negative' else 1]
   assert math.isclose(-score if sign=='negative' else score,expect,rel_tol=0,abs_tol=1e-12)
   x0=cut+l;x1=cut+r;rr=b_rem[l]-N;ll=l-b_begin[l];flanks=ll>=N and rr>=N
   c0=int(a['CADENCENO'][x0]);c1=int(a['CADENCENO'][x1-1])
   quality=tab['QUALITY'];id0=tab['CADENCENO'].astype(np.int64)
   qprev=np.flatnonzero((id0<c0)&(quality!=0));qnext=np.flatnonzero((id0>c1)&(quality!=0))
   def closest(q,prev):
    if not len(q):return None
    k=int(q[-1] if prev else q[0]);return dict(cadence=int(id0[k]),quality=int(quality[k]),distanceCadences=int(c0-id0[k] if prev else id0[k]-c1),timeBtjd=finite(tab['TIME'][k]))
   def context(col):
    allv=a[col].astype(float);event=stats(allv[x0:x1]);local=None;rank=None
    if event and flanks:
     bg=stats(np.r_[allv[x0-N:x0],allv[x1:x1+N]])
     if bg:local=dict(flanks=bg,deltaMean=event['mean']-bg['mean'],deltaPpm=(event['mean']/bg['mean']-1)*1e6 if col in ('SAP_FLUX','PDCSAP_FLUX') and bg['mean']>0 else None)
    if event and col in training and training[col] is not None:
     med,sp,ctr=training[col];rank=dict(n=len(med),medianRange=[float(med.min()),float(med.max())],trainingMedianOfWindowMedians=ctr,absoluteMedianDeviationRankCount=int(np.sum(abs(med-ctr)>=abs(event['median']-ctr))),trainingRange=[float(sp.min()),float(sp.max())],withinWindowRangeRankCount=int(np.sum(sp>=event['range'])))
    return dict(event=event,local=local,trainingWindowReference=rank)
   events.append(dict(tic=inp['tic'],sector=sec,sign=sign,durationCadences=N,score=score,startBtjd=float(t[x0]),endBtjd=float(t[x1-1]),startCadence=c0,endCadence=c1,rawFirstIndex=int(original_indices[x0]),rawLastIndex=int(original_indices[x1-1]),distanceToAcceptedSegmentStartCadences=int(ll),distanceToAcceptedSegmentEndCadences=int(rr),bothEqualDurationFlanks=bool(flanks),nearestFlagBefore=closest(qprev,True),nearestFlagAfter=closest(qnext,False),features={col:context(col) for col in ['SAP_FLUX','PDCSAP_FLUX']+telemetry}))
assert len(events)==16
result=dict(scope='ALL_16_EXISTING_EXTREMA_PHYSICAL_CONTEXT_NOT_CLASSIFICATION_NOT_CALIBRATION',plan_sha256=H(pr),fits=out,events=events,protectedAccess=False,calibrationEligible=False,fap=None)
q=here/'RESULT.json';raw=(json.dumps(result,sort_keys=True,indent=2,allow_nan=False)+'\n').encode()
if q.exists():assert q.read_bytes()==raw
else:q.write_bytes(raw)
print('sixteen extrema, verified fields',sum(sum(x['columns_checked'].values()) for x in out),'SHA',H(raw))
for r in events:
 print(r['sector'],r['sign'],r['durationCadences'],round(r['score'],5),r['distanceToAcceptedSegmentStartCadences'],r['distanceToAcceptedSegmentEndCadences'],[(col,round(v['local']['deltaMean'],6),None if v['local']['deltaPpm'] is None else round(v['local']['deltaPpm'],2)) for col,v in r['features'].items() if col in ['SAP_FLUX','PDCSAP_FLUX','SAP_BKG','POS_CORR1','POS_CORR2'] and v['local']])
