"""Forward comparison on common times. No simulations are calibration units."""
import json,sys,itertools,collections
import numpy as np
from detector import observations,aligned,indices,metrics,segments,H

if not __debug__:raise RuntimeError('Assertions required')
def crps(samples,truth):
    # The CRPS of the empirical distribution is E|X-y|-E|X-X'|/2.
    x=np.sort(samples)
    n=len(x)
    return float(np.mean(abs(x-truth))-x@(2*np.arange(n)+1-n)/n**2)

def run_case(groups,target,previous,hosts,length):
    n=199
    seed=[20261228,299,length,*target,*map(int,hosts)]
    test,clock,value,err=aligned(groups[target],hosts)
    history=[aligned(groups[p],hosts) for p in previous]
    assert all(t.max()<clock.min() and np.all(s>0) for c,t,y,s in history)
    z=[(y-np.median(y,axis=1,keepdims=True))/s for c,t,y,s in history]
    scales=np.array([np.sqrt(np.mean(a*a,axis=1)) for a in z])
    assert np.isfinite(scales).all() and (scales>0).all()
    logscale=np.log(scales)
    k=len(history)
    assert k>=2
    mean=logscale.mean(0)
    factor=(logscale-mean)*np.sqrt((1+1/k)/(k-1))
    assert np.allclose(factor.T@factor,(1+1/k)*np.cov(logscale.T),atol=1e-14)
    rng=np.random.default_rng(seed)
    donor=rng.integers(k,size=n)
    predicted=np.exp(mean+rng.normal(size=(n,k))@factor)
    lookup=[indices(c,test,length,rng,n) for c,_,_,_ in history]
    # Freeze all draws before reading test outcomes.
    observed=metrics(test,value[None,:,:])
    prior_only=np.vstack([u.min(1) for u in z]).min(0),np.vstack([u.max(1) for u in z]).max(0)
    hard=[dict(below=int(np.sum(value[i]/err[i]<prior_only[0][i])),
               above=int(np.sum(value[i]/err[i]>prior_only[1][i]))) for i in range(len(hosts))]
    result={}
    for mode in ('last','pooled','scale'):
        bucket=[]
        for ix in np.array_split(np.arange(n),12):
            draw=[]
            for j in ix:
                idx=k-1 if mode=='last' else donor[j]
                u=z[idx][:,lookup[idx][j]]
                if mode=='scale':u=u*(predicted[j]/scales[idx])[:,None]
                draw.append(u*err)
            values=np.array(draw)
            assert values.shape==(len(ix),len(hosts),len(test)) and np.isfinite(values).all()
            bucket.append(metrics(test,values))
        report={}
        for key,o in observed.items():
            samples=np.concatenate([q[key] for q in bucket])
            truth=float(o[0])
            assert len(samples)==n and np.isfinite(samples).all()
            score=crps(samples,truth)
            assert np.isclose(score,np.mean(abs(samples-truth))-np.mean(abs(samples[:,None]-samples))/2,
                              rtol=1e-11,atol=1e-16)
            report[key]=[truth,float(np.median(samples)),int((samples<=truth).sum()),int((samples>=truth).sum()),
                         score,float(np.ptp(samples))]
        result[mode]=report
    return dict(test=target,training=previous,hosts=hosts,length=length,simulations=n,cadences=len(test),
        gaps=len(segments(test))-2,donors=np.bincount(donor,minlength=k).tolist(),
        hard_support=hard,clock=H(clock.astype('>f8').tobytes()),historical_log_rms=logscale.tolist(),results=result)
def run():
    data=observations()
    cases=[]
    for target in sorted(data):
        for hosts in itertools.combinations(sorted(data[target]),2):
            prior=[p for p in sorted(data) if p[0]<target[0] and p[1:]==target[1:] and all(h in data[p] for h in hosts)]
            if len(prior)<2:continue
            for length in (90,360):
                print(target,hosts,length,file=sys.stderr,flush=True)
                cases.append(run_case(data,target,prior,hosts,length))
    assert cases
    summary={}
    for length in (90,360):
        by_metric=collections.defaultdict(list)
        for q in cases:
            if q['length']!=length:continue
            for key in q['results']['last']:
                by_metric[key.split('.')[-1]].append([q['results'][a][key] for a in ('last','pooled','scale')])
        stats={}
        for name,values in by_metric.items():
            mat=np.array(values)
            scores=mat[:,:,4]
            stats[name]=dict(n=len(values),outside=((mat[:,:,2]==0)|(mat[:,:,3]==0)).sum(0).tolist(),
                mean_crps=scores.mean(0).tolist(),mean_span=mat[:,:,5].mean(0).tolist(),
                better_than_last=(scores<scores[:,0:1]).sum(0).tolist())
        summary[length]=stats
    return dict(arms=['last','pooled','scale'],fields=['observed','median','at_most','at_least','crps','span'],
        summary=summary,cases=cases,qualified=0,terminal_maxima=None,calibration=False)
if __name__=='__main__':print(json.dumps(run(),separators=(',',':'),allow_nan=False))
