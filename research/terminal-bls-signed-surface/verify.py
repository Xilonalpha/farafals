import numpy as np,ctypes as ct,hashlib,struct,pathlib,json
P=pathlib.Path(__file__).parent;H=lambda b:hashlib.sha256(b).hexdigest();raw=(P/'LOCAL_INPUT.bin').read_bytes();plan=json.loads((P/'PLAN.json').read_text());assert H(raw)==plan['input_sha256'];pos=4;data={}
for _ in range(4):
 i,n=struct.unpack_from('>2i',raw,pos);pos+=8;data[i]=np.frombuffer(raw,'>f8',count=n*3,offset=pos).reshape(n,3).astype(float).T;pos+=24*n
assert struct.unpack_from('>i',raw,pos)==(10,);pos+=4
trace=pathlib.Path('/tmp/bls-surface.bin').read_bytes();dt=np.dtype([('i','>i4'),('ord','>i4'),('P','>f8'),('s','>f8'),('f','>i4'),('nr','>i4'),('bad','>i4'),('pos','>i4'),('neg','>i4'),('zero','>i4'),('pmax','>f8'),('nmax','>f8')]);assert dt.itemsize==64
k=np.frombuffer(trace,dtype=dt);assert len(k)==41749
lib=ct.CDLL('/tmp/bls-surface-independent.so');f=lib.surface
dptr=np.ctypeslib.ndpointer(np.float64,flags='C_CONTIGUOUS');iptr=np.ctypeslib.ndpointer(np.int32,flags='C_CONTIGUOUS');f.argtypes=[ct.c_int,dptr,dptr,dptr,ct.c_int,dptr,ct.c_int,ct.c_int,dptr,iptr];f.restype=ct.c_int
out=[]
for _ in range(10):
 i,di,n,bins,w,lo,hi=struct.unpack_from('>5i2d',raw,pos);pos+=36
 old=np.frombuffer(raw,'>f8',count=n,offset=pos);pos+=8*n;oc=np.frombuffer(raw,'>i4',count=3*n,offset=pos).reshape(n,3);pos+=12*n
 a=k[k['i']==i];assert len(a)==n and np.array_equal(a['ord'],np.arange(n))
 assert np.array_equal(a['s'],old),(i,np.max(abs(a['s']-old)),np.count_nonzero(a['s']!=old))
 assert np.array_equal(np.column_stack([a['f'],a['nr'],a['bad']]),oc)
 assert np.array_equal(a['f'],a['pos']+a['neg']+a['zero'])
 t,y,e=map(np.ascontiguousarray,data[di]);periods=np.ascontiguousarray(a['P'],dtype=np.float64)
 scores=np.empty((n,3));counts=np.empty((n,4),np.int32)
 assert f(len(t),t,y,e,n,periods,bins,w,scores,counts)==0
 assert np.array_equal(counts,np.column_stack([a['pos'],a['neg'],a['zero'],a['nr']]))
 expected=np.column_stack([a['s'],a['pmax'],a['nmax']]);diff=float(np.max(abs(expected-scores)));assert diff<1e-12
 g=plan['grids'][i];assert n==g['periods'] and int(a['f'].sum())==g['finite_windows']
 out.append(dict(grid_index=i,scope_index=di,band=g['band'],periods=n,finite=int(a['f'].sum()),positive_depth=int(a['pos'].sum()),negative_depth=int(a['neg'].sum()),zero_depth=int(a['zero'].sum()),max_pre_gate_positive_residue=float(a['pmax'].max()),max_negative_residue=float(a['nmax'].max()),archived_positive_max=float(old.max()),max_independent_difference=diff,ordered_output_sha256=H(a.tobytes()),periods_negative_max_exceeds_positive=int(np.sum(a['nmax']>a['pmax']))))
assert pos==len(raw)
print(json.dumps(dict(scope='ALL_TEN_ACTUALLY_EXECUTED_A_BLS_GRIDS_SIGNED_WINDOW_REPLAY_NOT_NULL',grid_count=len(out),periods=sum(x['periods']for x in out),finite_windows=sum(x['finite']for x in out),positive_depth=sum(x['positive_depth']for x in out),negative_depth=sum(x['negative_depth']for x in out),zero_depth=sum(x['zero_depth']for x in out),grids=out,max_independent_difference=max(x['max_independent_difference']for x in out),all_archived_period_scores_exact=True,all_archived_counts_exact=True,FAP=None,calibrationEligible=False),indent=2,sort_keys=True))
