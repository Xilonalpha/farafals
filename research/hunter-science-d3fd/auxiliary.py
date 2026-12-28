"""Cross-match all A/B grouped innovations with the original SPOC cadence numbers."""
import math,collections,sys,json
from pathlib import Path
import numpy as np
from detector import observations,fits,raw,read,here,last
if not __debug__:raise RuntimeError('Assertions required')
def table(row):
    reference,block=fits(row)
    data=raw(Path(row[3]))
    def head(start):
        h={}
        for i in range(start,len(data),80):
            line=data[i:i+80].decode('ascii')
            if line[:8].strip()=='END':return h,(i+80+2879)//2880*2880
            if line[8:10]=='= ':h[line[:8].strip()]=line[10:].split('/')[0].strip().strip("'").strip()
        raise ValueError('END not found')
    _,j=head(0)
    h,k=head(j)
    dtype=np.dtype([(h['TTYPE'+str(i)],{'E':'>f4','J':'>i4','D':'>f8'}[h['TFORM'+str(i)]])
                    for i in range(1,int(h['TFIELDS'])+1)])
    assert dtype.itemsize==int(h['NAXIS1']) and not any(l.startswith(('TSCAL','TZERO')) for l in h)
    q=np.frombuffer(data,dtype=dtype,offset=k,count=int(h['NAXIS2']))
    selected=q[(q['QUALITY']==0)&np.isin(q['TIME'],reference[0])]
    for k,data in zip(['TIME','PDCSAP_FLUX','PDCSAP_FLUX_ERR'],reference,strict=True):
        assert np.array_equal(selected[k],data)
    return selected,tuple(block)
def groups(t):
    step=math.ceil(len(t)/3600)
    cuts=np.r_[0,np.flatnonzero(np.diff(t)>.25)+1,len(t)]
    return [slice(i,min(i+step,b)) for a,b in zip(cuts,cuts[1:]) for i in range(a,b,step)]
def smooth(t,x):
    left=t.searchsorted(t-.5)
    right=t.searchsorted(t+.5,side='right')
    assert (right-left).max()<=512
    return np.array([np.median(x[i:j][np.isfinite(x[i:j])]) if np.isfinite(x[i:j]).any() else np.nan for i,j in zip(left,right)])
def robust(x):
    mid=np.nanmedian(x)
    s=1.4826*np.nanmedian(abs(x-mid))
    return (x-mid)/s if s>0 else np.full_like(x,np.nan)
def f(x):return float(x) if math.isfinite(x) else None
def check(row,expected,groups_native):
    data,block=table(row)
    bins=groups(data['TIME'])
    def avg(name):
        x=data[name].astype(float)
        return np.array([np.add.accumulate(x[b])[-1]/len(x[b]) for b in bins])
    t=avg('TIME')
    flux=avg('PDCSAP_FLUX')
    tr=smooth(t,flux)
    y=flux/tr-1
    e2=np.square(data['PDCSAP_FLUX_ERR'].astype(float))
    err=np.array([math.sqrt(np.add.accumulate(e2[b])[-1])/len(e2[b]) for b in bins])/tr
    ix=np.flatnonzero((tr>0)&(y>=-1)&(y<=.25))
    time,value,var,errors,series=np.array(expected).T
    assert np.array_equal(t[ix],time)
    np.testing.assert_allclose(series,y[ix],atol=2e-15,rtol=0)
    np.testing.assert_allclose(errors,err[ix],atol=0,rtol=1e-14)
    z=value/np.sqrt(var)
    i=int(np.argmax(abs(z)))
    assert i>0
    a,b=ix[i-1:i+1]
    result={}
    for col in ['SAP_FLUX','PDCSAP_FLUX','SAP_BKG','MOM_CENTR1','MOM_CENTR2','POS_CORR1','POS_CORR2']:
        x=avg(col)
        d=x-smooth(t,x)
        v=robust(d[ix])
        result[col]=[f(v[i-1]),f(v[i]),f(v[i]-v[i-1]),int(np.sum(~np.isfinite(v)))]
    c=data['CADENCENO'][bins[b]]
    associated=[]
    for star,(cad,clock,signal,_) in sorted(groups_native[block].items()):
        keep=np.isin(cad,c)
        associated.append(dict(tic=star,matched=int(keep.sum()),total=len(c),
                     mean=f(np.mean(robust(signal)[keep])) if keep.sum()==len(c) else None))
    return dict(block=block,compared=len(ix),innovation=float(z[i]),time=t[b],gap_min=(t[b]-t[a])*1440,
        cadence=c.tolist(),aux=result,same_ccd=associated)
def run(out):
    data=collections.defaultdict(list)
    for line in (out/'innovations.txt').read_text().splitlines():
        word,*r=line.split()
        if word=='HOST':tic=r[0]
        if word=='SERIES':lane=r[0]
        if word=='INNOV':data[tic,lane].append(list(map(float,r)))
    original=read(here/'LOSSES.json')['noise']
    grid=observations()
    tab=[l.split() for l in (last/'pairs.txt').read_text().splitlines()]
    result=[]
    for j,row in enumerate(tab):
        tic=row[0]
        lane='AB'[j%2]
        detail=check(row,data[tic,lane],grid)
        prev,=[n for n in original if n['tic']==tic]
        assert prev[lane]['extreme']==detail['innovation'] and prev[lane]['btjd']==detail['time']
        result.append(dict(tic=tic,side=lane,prior_flags=prev['prior_flags'],**detail))
    assert len(result)==12 and sum(q['compared'] for q in result)==38047
    return dict(columns=['previous','at_peak','change','unavailable_groups'],units='local departure / series robust scatter',
            same_ccd='Mean native robust score on the same spacecraft cadences, complete matches only',
            comparison='Descriptive, no causal assignments',rows=result,certifications=0)
if __name__=='__main__':print(json.dumps(run(Path(sys.argv[1])),indent=2,allow_nan=False))
