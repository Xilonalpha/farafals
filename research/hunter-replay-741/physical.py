"""Second implementation from two public pinned SPOC files. No worker or probability."""
import ctypes as ct
import hashlib
import json
import math
from pathlib import Path
import struct
import sys
import numpy as np
from reconstruct import read, raw, H

if not __debug__:
    raise RuntimeError("Run with assertions enabled")
pins=['4b2aa5d5584b4cc3f4e56eb6d39476ceb3d9176921d5074915f6dd70e189487e',
      '8fc37ca3d0e9f065f74505aaad536554b171627792f22bacb442e515603ed241']
signals=[None]+[dict(period=p,center=t,hours=h,ppm=d) for d in (250,800,3000)
                for p,t,h in [(2.317,1326.25,2.4),(4.731,1327.125,3.2)]]

def spoc(sector):
    data=raw(Path('repair_audit/lot101')/{1:'sample.fits',3:'sector3.fits'}[sector])
    assert H(data)==pins[sector//2]
    def header(start):
        fields={}
        for i in range(start,len(data),80):
            line=data[i:i+80].decode('ascii')
            name=line[:8].strip()
            if name=='END':
                return fields,((i+80+2879)//2880)*2880
            if line[8:10]=='= ':
                fields[name]=line[10:].split('/')[0].strip().strip("'").strip()
        raise ValueError("missing END")
    h,offset=header(0)
    assert h['NAXIS']=='0' and int(h['TICID'])==150428135 and int(h['SECTOR'])==sector
    h,offset=header(offset)
    assert h['TIMESYS']=='TDB' and float(h['BJDREFI'])==2457000 and float(h.get('BJDREFF','0'))==0
    assert float(h.get('TIMEZERO','0'))==0 and abs(float(h['TIMEDEL'])*86400-120)<.5
    types={'D':'>f8','E':'>f4','J':'>i4'}
    dtype=np.dtype([(h['TTYPE'+str(i)],types[h['TFORM'+str(i)]]) for i in range(1,int(h['TFIELDS'])+1)])
    assert dtype.itemsize==int(h['NAXIS1']) and not any(k.startswith(('TSCAL','TZERO')) for k in h)
    data=np.frombuffer(data,dtype=dtype,offset=offset,count=int(h['NAXIS2']))
    t,f,s=(data[name].astype(float) for name in ('TIME','PDCSAP_FLUX','PDCSAP_FLUX_ERR'))
    use=(data['QUALITY']==0)&np.isfinite(t)&np.isfinite(f)&np.isfinite(s)&(s>0)
    t,f,s=t[use],f[use],s[use]
    assert len(t)==(18279 if sector==1 else 12370) and np.all(np.diff(t)>1e-9)
    return t,f,s

def flatten(obs,sig):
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
    assert np.all((y>=-1)&(y<=.25))
    return t,y,err/baseline

def mask(data,p,e,h):
    dt=data[0]-e
    keep=np.abs(dt-np.rint(dt/p)*p)>min(h/24,p/8)
    return tuple(arr[keep] for arr in data)

def prepared(a):
    t,y,s=a
    return np.ascontiguousarray([t-t[0],y-np.median(y),1/(s*s)])

def identity(a):
    v=prepared(a)
    return H(struct.pack('>dq',a[0][0],v.size)+v.astype('>f8').tobytes())

def sector(b,box,phase):
    p=box['periodDays']
    e=box['epochBtjd']+phase*p
    t,y,s=b
    u=(t-e)/p
    epoch=np.floor(u+.5)
    half=box['durationHours']/(48*p)
    inside=(u-epoch>=-half)&(u-epoch<half)
    outside=~inside
    events,n=np.unique(epoch[inside],return_counts=True)
    if not (n>=2).any() or outside.sum()<5:
        return 0,0
    def middle(x):
        return np.partition(x,len(x)//2)[len(x)//2]
    base=middle(y[outside])
    noise=1.4826*middle(np.abs(y[outside]-base))
    dev=np.clip(y-base,-4*noise,4*noise)
    step=np.diff(t)
    pairs=outside[:-1]&outside[1:]&(step<=2*np.median(step))
    u,v=dev[:-1][pairs],dev[1:][pairs]
    power=np.sum(u*u+v*v)
    rho=np.clip(np.sum(2*u*v)/power,0,1) if power>0 and len(u)>=20 else 0
    hits=0
    for j in events[n>=2]:
        selected=inside&(epoch==j)
        m=int(selected.sum())
        lags=np.arange(1,m)
        corr=1+2*np.sum((1-lags/m)*np.power(rho,lags))
        drop=base-y[selected]
        sigma=s[selected]
        threshold=np.maximum(2*sigma,.25*box['depthPpm']/1e6*(1+base))
        variance=np.sum(np.maximum(sigma,noise)**2)
        hits+=int((drop>=threshold).sum()>=2 and drop.sum()>=3*np.sqrt(variance*corr))
    return int((n>=2).sum()),hits

def check_b(b,row):
    if row is None:
        return 0
    base=row['holdout']['baseline']
    box=row['box']
    assert sector(b,box,0)==(base['covered'],base['supported'])
    assert len(base['controls']) in (0,3)
    if not base['controls']:
        assert base['covered']==0
    for c in base['controls']:
        assert sector(b,box,c['percent']/100)==(c['covered'],c['hits'])
    return 1+len(base['controls'])

def kernel(lib):
    fold=ct.CDLL(str(lib.resolve())).fold
    vector=np.ctypeslib.ndpointer(np.float64,ndim=1,flags='C_CONTIGUOUS')
    counts=np.ctypeslib.ndpointer(np.int32,ndim=1,flags='C_CONTIGUOUS')
    fold.argtypes=[ct.c_int,vector,vector,vector,ct.c_int,ct.c_int,vector,vector,counts]
    fold.restype=ct.c_int
    return fold

def solve(fold,a,bins,periods):
    t,y,s=a
    n=len(periods)
    result=np.empty(n)
    support=np.empty(n,dtype=np.int32)
    assert np.all(np.isfinite(periods)&(periods>=.01)&(periods<100)) and bins in (256,512)
    assert fold(len(t),t-t[0],y,1/(s*s),bins,n,periods,result,support)==0
    return result,support

def grid(fold,root,a,record):
    w=record['window']
    n=w['gridPoints']
    assert 1<n<100000
    name=record['lane']
    scale=(math.log(w['maximum'])-math.log(w['minimum']))/(n-1)
    periods=np.array([w['maximum']*math.exp(-j*scale) for j in range(n)])
    periods[-1]=w['minimum']
    power,count=solve(fold,a,512 if name=='dense' else 256,periods)
    score=np.fromfile(root/(name+'.scores'),dtype='>f8')
    number=np.fromfile(root/(name+'.window-counts'),dtype='>i4').reshape(n,3)
    assert np.array_equal(number[:,0],count) and not number[:,1:].any()
    assert len(score)==n and np.allclose(score,power,rtol=1e-10,atol=1e-18)
    assert power.argmax()==score.argmax()==record['order']['firstMaximumOrdinal']
    estimate=(power.max()-power.mean())/power.std()
    d=abs(estimate-record['fit']['uncensoredSde'])
    assert d<1e-9
    return dict(periods=n,windows=int(count.sum()),max_abs_error=float(abs(score-power).max()),
                sde_delta=float(d))

def trials(fold,a,records):
    periods=np.array([r['trial'] for r in records],dtype=float)
    power,count=solve(fold,a,256,periods)
    ref=np.array([r['fit']['maximumSignalResidue'] for r in records])
    assert np.array_equal(count,[r['fit']['fixedTrialEstimableWindows'] for r in records])
    assert np.allclose(ref,power,rtol=1e-10,atol=1e-18) and ref.argmax()==power.argmax()
    return float(abs(ref-power).max())

def pairs(work):
    clean,follow=work/'clean',work/'follow1'
    data=read(clean/'complete.json')
    assert data['cases']==signals and data['inputs']==pins and data['calibrationEligible'] is False
    original=[spoc(i) for i in [1,3]]
    for i,sig in enumerate(signals):
        a,b=[flatten(x,sig) for x in original]
        label=f'case-{i}'
        yield clean/label,a,b
        if sig:
            args=sig['period'],sig['center'],sig['hours']
            yield clean/(label+'-forced'),mask(a,*args),mask(b,*args)
        if i==6:
            info=read(follow/'numerical.json')[label]['maskFromA']
            chosen=read(clean/label/'discovery.json')['scans'][0]['fit']['diagnosticBox']
            assert all(info[k]==chosen[k] for k in ['periodDays','epochBtjd','durationHours'])
            args=info['periodDays'],info['epochBtjd'],info['durationHours']
            yield follow/(label+'-autonomous-numerical'),mask(a,*args),mask(b,*args)

def verify_photometry(work):
    fold=kernel(work/'fold.so')
    out={}
    for root,a,b in pairs(work):
        record=read(root/'discovery.json')
        vet=read(root/'validation.json')
        assert len(a[0])==record['nA'] and len(b[0])==record['nB']
        assert identity(a)==record['preparedSha']
        scans=[grid(fold,root,a,r) for r in record['scans']]
        fixed=trials(fold,a,record['fixed'])
        review=list(vet['reviews'].values())+vet['nativeB']+vet['fixedB']
        checks=sum(check_b(b,r) for r in review)
        out[root.name]=dict(nA=len(a[0]),nB=len(b[0]),input=identity(a),B_checks=checks,
            grids=len(scans),periods=sum(x['periods'] for x in scans),windows=sum(x['windows'] for x in scans),
            grid_error=max(x['max_abs_error'] for x in scans),sde_error=max(x['sde_delta'] for x in scans),
            fixed_trials=len(record['fixed']),fixed_error=fixed)
        print(root.name,'verified',file=sys.stderr)
    assert len(out)==14
    sums={k:sum(r[k] for r in out.values()) for k in ['B_checks','grids','periods','windows','fixed_trials']}
    maxima={k:max(r[k] for r in out.values()) for k in ['grid_error','sde_error','fixed_error']}
    return dict(scope='post-hoc independent photometry check, no population or probability',
                sums=sums,maxima=maxima,cases=out)

if __name__=='__main__':
    print(json.dumps(verify_photometry(Path(sys.argv[1])),indent=2,allow_nan=False))
