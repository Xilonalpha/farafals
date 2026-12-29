"""Call the unchanged BSD-licensed vendored run_bls with both documented objectives.
This host-only reference uses the original exact source, not a new detector.
No change to live native objective or sealed original candidate.
"""
import ctypes as C,sys,hashlib,json,math,struct
from pathlib import Path
import numpy as np
p=Path(sys.argv[1]);H=lambda b:hashlib.sha256(b).hexdigest()
prior=p/'terminal-white-information/reconcile.py';assert H(prior.read_bytes())=='0360e2e817d3cdbb0760273f1dafd230187cedee4d5e6d0acd6f6344ecf87d5d'
source=p/'terminal-white-envelope/vendor-bls.c';assert H(source.read_bytes())=='c278224544ab517de9089183779de5dec7e6e3137ad7d68ac1744be1cb3fda56'
library=p/'terminal-white-envelope/vendor-bls.so'
run=C.CDLL(str(library)).run_bls
arr=np.ctypeslib.ndpointer(dtype=np.float64,ndim=1,flags='C_CONTIGUOUS')
run.argtypes=[C.c_int,arr,arr,arr,C.c_int,arr,C.c_int,arr,C.c_int,C.c_int]+[arr]*7
run.restype=C.c_int
expected=(p/'terminal-white-envelope/RESULT.json').read_bytes();assert H(expected)=='f9ddd098b2cb551ddbab0f569d172a96ec6aed4613ff41a492f0b42a806501ad'
idx={(x['tic'],x['pass'],x['rank']):x for x in json.loads(expected)['native']};assert len(idx)==48
def evaluate(t,y,w,period,objective):
 durations=np.array([period*(i+1)/256.0 for i in range(25)])
 out=[np.zeros(1,dtype=float) for _ in range(7)];pp=np.array([period])
 assert run(len(t),t,y,w,1,pp,25,durations,10,objective,*out)==0
 return [float(x[0]) for x in out]
prefix=prior.read_text()
prefix=prefix[:prefix.index('  reviews={}')].replace('rows=[];weights=[]','rows=[];weights=[];results=[]')
suffix="""
  for roster in m['nativeStatusRosters']:
   pn=got[roster['preparedInputSha256']];v=prepared(pp[pn])
   for x in roster['sidecars']:
    b=z.read(root+x['path']);assert H(b)==x['sha256'];r0=json.loads(b);assert r0['aSealSha256']==x['aSealSha256']
    e=idx[(tic,pn,r0['rank'])];assert e['seal_sha256']==x['aSealSha256']
    period=struct.unpack('>d',struct.pack('>q',int(r0['trialPeriodBits'])))[0]
    old=evaluate(*v,period,1)
    archive=[struct.unpack('>d',struct.pack('>q',int(w)))[0] for w in r0['originalRawWords']]
    assert np.array_equal(old,archive),(tic,pn,r0['rank'],old,archive)
    new=evaluate(*v,period,0)
    assert new[0]==new[5]
    q=new[0]**2;assert math.isclose(q,e['maximum_q_over_same_native_windows'],rel_tol=1e-12,abs_tol=1e-12)
    start,width=e['maximum_q_bin_width'];db=period/256/10
    assert math.isclose(new[3],width*db,rel_tol=1e-13)
    assert math.isclose(new[4],(start*db+.5*width*db)%period,rel_tol=1e-13,abs_tol=1e-13)
    results.append({'tic':tic,'pass':pn,'rank':r0['rank'],'original_7_words_exact':True,'snr_objective_q':q,'python_max_q':e['maximum_q_over_same_native_windows'],'absolute_q_error':abs(q-e['maximum_q_over_same_native_windows']),'objective0_raw_return':new})
assert len(results)==48
print(json.dumps({'scope':'UNCHANGED_VENDOR_NATIVE_BOTH_OBJECTIVES_HOST_PARITY_ONLY','vendor_sha256':H(source.read_bytes()),'host_library_sha256':H(library.read_bytes()),'rows':results,'FAP':None,'FPP':None,'NFPP':None},indent=2,sort_keys=True,allow_nan=False))
"""
scope={'__name__':'__main__','evaluate':evaluate,'idx':idx,'source':source,'library':library}
exec(compile(prefix+suffix,'reuse_exact_A_preparation_native_objectives','exec'),scope)
