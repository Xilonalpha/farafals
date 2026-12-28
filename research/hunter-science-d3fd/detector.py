"""Forward held-sector test of synchronized, signed, gap-aware block resampling.
Development discrepancy experiment only. No simulated independent stars.
"""
import numpy as np
from pathlib import Path
import json,itertools,collections,sys,hashlib,math
here=Path(__file__).resolve().parent
last=here.parent/'hunter-completion-8d86'
sys.path.insert(0,str(last))

from audit_pairs import fits,flatten,read,H,raw
if not __debug__:raise RuntimeError('Assertions required')
def admitted(obs,sig):
    t,original,err=obs
    f=original.copy()
    if sig:
        p=sig['period']
        x=t-sig['center']
        f[np.abs(x-p*np.rint(x/p))<=sig['hours']/48]*=1-sig['ppm']/1e6
    step=math.ceil(len(t)/3600)
    ends=np.r_[0,np.flatnonzero(np.diff(t)>.25)+1,len(t)]
    groups=[slice(i,min(i+step,b)) for a,b in zip(ends,ends[1:]) for i in range(a,b,step)]
    def group_mean(arr):
        return np.array([np.add.accumulate(arr[g])[-1]/(g.stop-g.start) for g in groups])
    centers,means=group_mean(t),group_mean(f)
    left=centers.searchsorted(centers-.5)
    right=centers.searchsorted(centers+.5,side='right')
    med=np.array([np.median(means[l:r]) for l,r in zip(left,right)])
    a=np.clip(centers.searchsorted(t,side='right')-1,0,len(med)-2)
    b=a+1
    gap=centers[b]-centers[a]
    x=(t-centers[a])/gap
    baseline=np.where((gap<=.25)&(x>=0)&(x<=1),med[a]*(1-x)+med[b]*x,
                      np.where(x>.5,med[b],med[a]))
    assert np.all(baseline>0)
    y=f/baseline-1
    valid=(y>=-1)&(y<=.25)
    return t[valid],y[valid],(err/baseline)[valid]

def product(row):
    obs,block=fits(row)
    buf=raw(Path(row[3]))
    def header(start):
        h={}
        for i in range(start,len(buf),80):
            line=buf[i:i+80].decode('ascii')
            if line[:8].strip()=='END':return h,(i+80+2879)//2880*2880
            if line[8:10]=='= ':h[line[:8].strip()]=line[10:].split('/')[0].strip().strip("'").strip()
        raise ValueError('missing END')
    primary,j=header(0)
    h,k=header(j)
    assert h['TTYPE1']=='TIME' and h['TTYPE3']=='CADENCENO' and [h[f'TFORM{i}'] for i in range(1,4)]==['D','E','J']
    stride,n=int(h['NAXIS1']),int(h['NAXIS2'])
    t=np.ndarray(n,dtype='>f8',buffer=buf,offset=k,strides=(stride,))
    cad=np.ndarray(n,dtype='>i4',buffer=buf,offset=k+12,strides=(stride,))
    valid=np.isin(t,obs[0])
    assert np.array_equal(t[valid],obs[0]) and np.all(np.diff(cad[valid])>0)
    t1,y,err=admitted(obs,None)
    keep=np.isin(obs[0],t1)
    assert np.array_equal(obs[0][keep],t1)
    if not keep.all():print("Kotlin range exclusion",row[:2],int((~keep).sum()),file=sys.stderr)
    return block,cad[valid][keep],t1,y,err

def observations():
    groups=collections.defaultdict(dict)
    for line in (here/'public.txt').read_text().splitlines():
        r=line.split()
        identity,c,t,v,err=product(r[:4])
        assert identity==[int(r[i]) for i in [1,4,5]]
        assert len(t)==len(c) and np.all(err>0)
        groups[tuple(identity)][r[0]]=(c,t,v,err)
    return groups
def aligned(group,stars):
    m=group[stars[0]][0]
    for s in stars[1:]:m=np.intersect1d(m,group[s][0],assume_unique=True)
    data=[]
    for s in stars:
        i=np.searchsorted(group[s][0],m)
        assert np.array_equal(group[s][0][i],m)
        data.append(np.array([v[i] for v in group[s][1:]]))
    assert np.all(np.diff(m)>0)
    return (m,*np.array(data).transpose(1,0,2))
def segments(c):
    return np.r_[0,1+np.flatnonzero(np.diff(c)!=1),len(c)]
def indices(train,test,length,rng,n):
    # Every block is contiguous on the detector. No block straddles either gap.
    A,B=map(segments,(train,test))
    j=np.empty((n,len(test)),dtype=np.int32)
    assert np.max(np.diff(A))>=length
    for a,b in zip(B,B[1:]):
        for left in range(a,b,length):
            size=min(length,b-left)
            weights=np.maximum(np.diff(A)-size+1,0)
            end=weights.cumsum()
            q=rng.integers(end[-1],size=n)
            r=np.searchsorted(end,q,side='right')
            start=A[r]+q-(end-weights)[r]
            assert np.all(train[start+size-1]-train[start]==size-1)
            j[:,left:left+size]=start[:,None]+np.arange(size)
    return j
def corr(a,b):
    x=a-a.mean(-1,keepdims=True)
    y=b-b.mean(-1,keepdims=True)
    return (x*y).sum(-1)/np.sqrt((x*x).sum(-1)*(y*y).sum(-1))
def metrics(c,y):
    # y is [realizations, simultaneous stars, common timestamps].
    out={}
    for i,x in enumerate(y.transpose(1,0,2)):
        z=x-x.mean(-1,keepdims=True)
        sd=np.sqrt(np.mean(z*z,-1))
        out[f'{i}.variance']=sd**2
        out[f'{i}.skew']=(z*z*z).mean(-1)/(sd**3)
        out[f'{i}.min']=x.min(-1)
        out[f'{i}.max']=x.max(-1)
        for k in (1,30):
            valid=(c[k:]-c[:-k]==k)
            out[f'{i}.lag{k}']=corr(x[:,:-k][:,valid],x[:,k:][:,valid])
        for h in range(i):out[f'{h}.{i}.correlation']=corr(x,y[:,h])
    return out
def one(groups,a,b,stars,length):
    train,tt,y,e=aligned(groups[a],stars)
    test,t,v,err=aligned(groups[b],stars)
    rng=np.random.default_rng([20261228,*a,*b,length])
    j=indices(train,test,length,rng,199)
    standardized=(y-np.median(y,axis=1,keepdims=True))/e
    observed=metrics(test,v[None,:,:])
    batches=[]
    for batch in np.array_split(j,10):
        sim=standardized[:,batch].transpose(1,0,2)*err[None,:,:]
        assert sim.shape==(len(batch),len(stars),len(test)) and np.isfinite(sim).all()
        batches.append(metrics(test,sim))
    diagnostics={}
    for k,y0 in observed.items():
        value=float(y0[0])
        samples=np.concatenate([x[k] for x in batches])
        assert samples.size==199 and np.isfinite(samples).all() and math.isfinite(value)
        # Numerical ordering only, no significance test or multiple-test claim.
        diagnostics[k]=[value,float(np.median(samples)),int((samples<=value).sum()),int((samples>=value).sum())]
    return dict(train=a,test=b,sources=stars,length=length,training_rows=len(train),test_rows=len(test),
        segments=[len(segments(x))-1 for x in (train,test)],
        omitted=[len(groups[b][s][0])-len(test) for s in stars],
        training_clock=H(tt.astype('>f8').tobytes()),test_clock=H(t.astype('>f8').tobytes()),
        draw_indices=H(j.astype('>i4').tobytes()),diagnostics=diagnostics)
def run():
    groups=observations()
    result=[]
    for a,b in itertools.combinations(sorted(groups),2):
        stars=sorted(set(groups[a])&set(groups[b]))
        if a[1:]!=b[1:] or len(stars)<2:continue
        for length in (90,360):
            result.append(one(groups,a,b,stars,length))
            print(a,b,length,file=sys.stderr,flush=True)
    assert len(result)==20
    counts={}
    for length in (90,360):
        counter=collections.defaultdict(lambda:[0,0,0])
        for row in result:
            if row['length']!=length:continue
            for key,(_,_,l,r) in row['diagnostics'].items():
                tag=key.split('.')[-1]
                counter[tag][0]+=1
                counter[tag][1]+=int(l==0)
                counter[tag][2]+=int(r==0)
        counts[length]=dict(counter)
    return dict(scope='STRESS_ONLY_PUBLIC_PAIRED_BLOCKS',fields=['observed','draw_median','less_or_equal','greater_or_equal'],
                count_fields=['n','below_all_199','above_all_199'],summary=counts,runs=result,certified=0,fap=None)
if __name__=='__main__':print(json.dumps(run(),separators=(',',':'),allow_nan=False))
