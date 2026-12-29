"""Paired observed-series counterfactual, B known clock only."""
from pathlib import Path
import collections,json,sys
import numpy as np
from losses import read,fits,flatten,root,sector,events
if not __debug__:raise RuntimeError('Assertions required')
def solve(data,p,t0):
    t,y,s=data
    phase=(t-t0)/p
    epoch=np.floor(phase+.5)
    half=2.2/(48*p)
    inside=(phase-epoch>=-half)&(phase-epoch<half)
    assert np.array_equal(inside,np.abs(t-t0-p*np.rint((t-t0)/p))<=2.2/48)
    other=~inside
    def med(x):return np.sort(x)[len(x)//2]
    base=med(y[other])
    noise=1.4826*med(abs(y[other]-base))
    dev=np.clip(y-base,-4*noise,4*noise)
    link=other[:-1]&other[1:]&(np.diff(t)<=2*np.median(np.diff(t)))
    u,v=dev[:-1][link],dev[1:][link]
    assert len(u)>=20
    rho=float(np.clip(2*(u@v)/(u@u+v@v),0,1))
    limits=[]
    for j in np.unique(epoch[inside]):
        sel=inside&(epoch==j)
        m=int(sel.sum())
        if m<2:continue
        drop=base-y[sel]
        response=1+y[sel]
        scaled=response-.25*(1+base)
        assert np.min(scaled)>0
        both=np.maximum((2*s[sel]-drop)/response,-drop/scaled)
        points=max(0.,np.sort(both)[1])
        lag=np.arange(1,m)
        corr=1+2*np.sum((1-lag/m)*rho**lag)
        integral=max(0.,(3*np.sqrt(corr*np.square(np.maximum(s[sel],noise)).sum())-drop.sum())/response.sum())
        limits.append([int(j),float(1e6*points),float(1e6*integral)])
    return inside,limits,rho
def inspect(out):
    groups=collections.defaultdict(list)
    for line in (root/'public.txt').read_text().splitlines():
        r=line.split()
        groups[int(r[0])].append(r[:4])
    result=[]
    for tic,group in sorted(groups.items()):
        if len(group)<3:continue
        obs=fits(group[-1])[0]
        base=flatten(obs,None)
        q=read(out/'multi'/f'{tic}-50-one.json')
        p,t=q['pInjected'],q['trueEpoch']
        use,limits,rho=solve(base,p,t)
        n=len(limits)
        dmax=max(max(a,b) for _,a,b in limits)
        assert n>=3 and .01<dmax<1e6
        def ideal(ppm):
            y=base[1].copy()
            y[use]-=(1+y[use])*ppm/1e6
            b=(base[0],y,base[2])
            box=dict(periodDays=p,epochBtjd=t,durationHours=2.2,depthPpm=ppm)
            actual=events(b,box,0)[-1]
            assert actual==[j for j,a,c in limits if max(a,c)<=ppm]
            controls=[sector(b,box,s) for s in (.25,.5,.75)]
            assert min(c[0] for c in controls)>0
            return b,box,len(actual),max(c[1] for c in controls)
        assert ideal(dmax-.001)[2]<n and ideal(dmax+.001)[2]==n
        record=dict(tic=tic,n=n,rho=rho,min_full_support_ppm=dmax,limits=limits,points=[])
        for ppm in (50,100,150,250):
            fixed,box,support,control=ideal(ppm)
            original=flatten(obs,dict(period=p,center=t,hours=2.2,ppm=ppm))
            archive=read(out/'multi'/f'{tic}-{ppm}-one.json')
            assert (archive['pInjected'],archive['trueEpoch'])==(p,t)
            k,a=sector(original,box,0)
            assert k==n and a==archive['oracleBEvents']['supported']
            observed=base[1][use]-original[1][use]
            denominator=base[1][use]-fixed[1][use]
            ratio=float(observed.sum()/denominator.sum())
            record['points'].append(dict(ppm=ppm,response=ratio,actual_supported=a,
                fixed_supported=support,fixed_control=control,fixed_full_support_clean=support==n and control==0))
        result.append(record)
    assert len(result)==7
    summary=[]
    for i,ppm in enumerate((50,100,150,250)):
        rows=[z['points'][i] for z in result]
        r=[x['response'] for x in rows]
        summary.append(dict(ppm=ppm,covered=sum(x['n'] for x in result),actual=sum(x['actual_supported'] for x in rows),
            fixed=sum(x['fixed_supported'] for x in rows),fixed_full_support_clean=sum(x['fixed_full_support_clean'] for x in rows),
            response_min_median_max=[min(r),float(np.median(r)),max(r)]))
    return dict(method='B event diagnostic with known clock. No A search, promotion or FAP.',
        units='ppm',limit_columns=['epoch','two_points','correlated_sum'],summary=summary,hosts=result)
if __name__=='__main__':print(json.dumps(inspect(Path(sys.argv[1])),indent=2,allow_nan=False))
