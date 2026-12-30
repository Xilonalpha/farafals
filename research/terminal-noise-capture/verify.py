"""Recompute all actual likelihoods from prior authenticated public FITS-derived input."""
import ctypes as ct,pathlib,struct,hashlib,json,numpy as np
P=pathlib.Path(__file__).parent;R=P.parent;H=lambda b:hashlib.sha256(b).hexdigest()
raw=(R/'terminal-pooled-gls-reconstruction/LOCAL_INPUT.bin').read_bytes();assert H(raw)=='86e2c357d810358196e59bb619792246dafbdb582d91bce73817fcc4889c6ceb'
cl=(R/'terminal-joint-stack-reconstruction/CLOCKS.bin').read_bytes();assert H(cl)=='4bf66aeb9b32f151b7c151cba45de05bab761a6cbba5481e7f92ac74c0061009'
pos=4;data={}
for _ in range(2):
 di,=struct.unpack_from('>i',raw,pos);pos+=4
 for j in range(2):
  side,n=struct.unpack_from('>ci',raw,pos);pos+=5;data[di,side.decode()]=np.frombuffer(raw,'>f8',count=3*n,offset=pos).reshape(n,3).astype(float);pos+=24*n
lib=ct.CDLL('/tmp/noise-independent.so');f=lib.profile;ptr=np.ctypeslib.ndpointer(dtype=np.float64,ndim=1,flags='C_CONTIGUOUS');f.argtypes=[ct.c_size_t,ptr,ptr,ptr,ct.c_double,ct.c_double,ct.c_double];f.restype=ct.c_double
lines=(P/'CAPTURE.tsv').read_text().splitlines();arch=[json.loads(l)for l in (R/'terminal-joint-stack-reconstruction/KOTLIN.jsonl').read_text().splitlines()]
result=[]
for i in range(5):
 idx,di,sa,sb,p,e,h,dep=struct.unpack_from('>iiiidddd',cl,4+i*48);assert idx==i
 a=data[di,'A'];t=a[:,0];mask=np.abs((t-e)-np.rint((t-e)/p)*p)>(h/24+120/86400)/2
 points=a[mask];t,y,err=np.ascontiguousarray(points.T)
 index,status,hashinput,n,ntrial,nfinite,unavail,tracehash,maximum,white,amp,tau,jit,wjit=lines[i].split('\t')
 assert int(index)==i and status=='COMPLETED_A_ONLY_TRIALS' and int(n)==len(t) and H(points.astype('>f8').tobytes())==hashinput
 rawtrace=(P/f'LOCAL_TRACE_{i}.bin').read_bytes();assert H(rawtrace)==tracehash and len(rawtrace)==238*34
 rec=list(struct.iter_unpack('>BdddBd',rawtrace));assert [x[0]for x in rec]==[0]*31+[1]*135+[2]*72
 assert all(x[4]==1 for x in rec) and int(ntrial)==int(nfinite)==238 and int(unavail)==0
 best=max(rec,key=lambda x:x[5]);wb=max(rec[:31],key=lambda x:x[5])
 assert best[1:4]==tuple(map(float,(amp,tau,jit))) and best[5]==float(maximum)
 assert wb[3]==float(wjit)and wb[5]==float(white)
 assert float(maximum)==arch[i]['A_profileLogLikelihood'] and float(white)==arch[i]['A_whiteProfileLogLikelihood']
 errs=[abs(f(len(t),t,y,err,x[1],x[2],x[3])-x[5]) for x in rec]
 assert max(errs)<1e-6,max(errs)
 result.append(dict(clock_index=i,rows=len(t),trials=238,white_trials=31,correlated_grid_trials=135,coordinate_trials=72,distinct_parameter_triples=len(set(x[1:4]for x in rec)),maximum_likelihood_absolute_error=max(errs),ordered_trials_sha256=tracehash,input_sha256=hashinput,selected_likelihood=float(maximum),white_likelihood=float(white)))
o=dict(scope='A_ONLY_ACTUAL_NOISE_TRIAL_CUSTODY_NOT_CALIBRATION',cases=result,total_trials=1190,all_estimates_unchanged=True,independent_likelihoods=1190,maximum_absolute_error=max(x['maximum_likelihood_absolute_error']for x in result),protected_access=False,calibrationEligible=False,FAP=None)
print(json.dumps(o,indent=2,sort_keys=True))
