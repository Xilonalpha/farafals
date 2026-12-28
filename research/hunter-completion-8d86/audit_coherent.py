"""Recompute six original A-only coherent frequency maxima and counts from the public LC."""
from audit_pairs import fits,flatten
import pathlib,struct,json,sys,numpy as np,math
if not __debug__: raise RuntimeError("Assertions required")
root=pathlib.Path(sys.argv[1]); record=json.loads((root/'terminal-receipt.json').read_text()); p=next(x for x in record['verifiedProducts'] if x['lane']=='FITS_A')
a,_=fits([str(record['tic']),str(p['sector']),p['sha256'],str(root/'fits'/(p['sha256']+'.fits'))]);t,y,s=flatten(a,None)
cut=np.searchsorted(t,(t[0]+t[-1])/2); groups=[(t[:cut],y[:cut],s[:cut]),(t[cut:],y[cut:],s[cut:])]
q=next(root.glob('coherent-original-grid-v1/*/*.bin')).read_bytes(); magic,n,d,origin,f0,df=struct.unpack('>4siiddd',q[:36]);assert magic==b'COH1' and origin==t[0]
durations=np.frombuffer(q,dtype='>f8',offset=36,count=d); raw=list(struct.iter_unpack('>dqq',q[36+8*d:]));assert len(raw)==n
results=[]
for i in range(n):
 f=f0+i*df; moments=[]
 for T,Y,S in groups:
    w=(1/S)/S; cells=np.floor(((T-origin)*f-np.floor((T-origin)*f))*512).astype(int); assert cells.min()>=0 and cells.max()<512
    W=np.bincount(cells,weights=w,minlength=512); L=np.bincount(cells,weights=w*(Y-Y[0]),minlength=512)
    moments.append((np.r_[0,np.cumsum(np.tile(W,2))],np.r_[0,np.cumsum(np.tile(L,2))]))
 count=0; best=0
 for duration in durations:
    width=math.floor(duration*f*512+0.5); assert 0<width<512
    valid=np.ones(512,dtype=bool); info=np.zeros(512); rhs=np.zeros(512)
    for W,L in moments:
       w=W[width:width+512]-W[:512]; l=L[width:width+512]-L[:512];total=W[512];
       valid &= (w>0)&(w<total);info+=w*(total-w)/total; rhs+=(w/total)*L[512]-l
    valid&=(info>0)&np.isfinite(info)&np.isfinite(rhs); count+=int(valid.sum()); gain=np.zeros(512); z=valid&(rhs>0);gain[z]=(rhs[z]/np.sqrt(info[z]))**2;best=max(best,float(gain.max()))
 ref,m,bad=raw[i];assert count==m and bad==0 and math.isclose(best,ref,rel_tol=1e-10,abs_tol=1e-13),(i,best,ref,count,m)
 results.append(dict(frequency_index=i,finite_templates=count,absolute_error=abs(best-ref),maximum_conditional_white_gain=best))
print(json.dumps(dict(scope='INDEPENDENT_COHERENT_A_ONLY_NUMERICAL_REPLAY_NOT_FAP',records=results,finite_templates=sum(r['finite_templates'] for r in results),largest_absolute_error=max(r['absolute_error'] for r in results),calibrationEligible=False),indent=2))
