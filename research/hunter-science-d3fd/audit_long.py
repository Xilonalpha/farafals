"""Second reduction by sorted circular offsets and weighted range sums."""
import json,sys,math,collections
from pathlib import Path
import numpy as np
from verify import root,read,raw,H,sector_check,fits
from detector import admitted
if not __debug__:raise RuntimeError('Assertions required')
def refit(train,g,seed):
    step=(math.log(g['maximum'])-math.log(g['minimum']))/(g['gridPoints']-1)
    d=seed['h']/24
    shift=np.arange(-8,9)*d/8
    prep=[]
    for t,y,s in train:
        w=1/(s*s)
        prep.append((t-seed['t'],w,w*(np.average(y,weights=w)-y),w.sum()))
    best=None
    finite=0
    for i in range(129):
        period=seed['p']*math.exp((i-64)*step/32)
        if not g['minimum']<=period<=g['maximum']:continue
        loss=np.zeros(len(shift))
        info=loss.copy()
        for dt,w,y,total in prep:
            phase=dt-period*np.rint(dt/period)
            active=np.flatnonzero(abs(phase)<=1.5*d)
            ix=active[np.argsort(phase[active])]
            start=np.searchsorted(phase[ix],shift-d/2)
            stop=np.searchsorted(phase[ix],shift+d/2,side='right')
            def interval(a):
                sums=np.r_[0,a[ix].cumsum()]
                return sums[stop]-sums[start]
            value=interval(w)
            loss+=interval(y)
            info+=value*(1-value/total)
        good=info>0
        finite+=int(good.sum())
        power=np.divide(np.maximum(0,loss)**2,info,out=np.full_like(info,-np.inf),where=good)
        k=int(power.argmax())
        if best is None or power[k]>best[0]:
            best=(power[k],i*17+k,period,seed['t']+shift[k],max(0.,loss[k])/info[k])
    return best,finite

def run(out):
    groups=collections.defaultdict(list)
    for line in (root/'public.txt').read_text().splitlines():
        r=line.split()
        groups[r[0]].append(r[:4])
    cases=[]
    for tic,rows in groups.items():
        if len(rows)<=3:continue
        obs=[fits(q)[0] for q in rows]
        for depth in (0,50,100,150,250):
            name=f'{tic}-{depth}-two'
            original=read(out/'multi'/(name+'.json'))
            source=original['diagnostics']['K']
            p=original['pInjected']
            e=obs[0][0][0]+p*original['phase']
            sets=[admitted(x,dict(period=p,center=e,hours=2.2,ppm=depth)) for x in obs]
            train,b=sets[:-1],sets[-1]
            path=out/'long'/(name+'.fit')
            measured=read(out/'long'/(name+'.json'))
            assert H(raw(path))==measured['sha256'] and measured['A']==[len(x[0]) for x in train]
            fit=read(path)
            z,n=refit(train,original['grid'],source)
            assert z[1]==fit['index'] and n==fit['finite'] and source['h']==fit['h']
            assert np.allclose([z[0],*z[2:]],[fit[k] for k in ('gain','p','t','depth')],atol=1e-12,rtol=1e-10)
            status=sector_check(b,dict(periodDays=fit['p'],epochBtjd=fit['t'],durationHours=fit['h'],depthPpm=1e6*fit['depth']),measured['B'])
            assert measured['repeat']==(status=='REPEATED' and measured['B']['covered']>=3)
            def classify(box,record):
                delta=lambda t:abs(math.remainder(t-box['t'],box['p']))
                hit=abs(box['p']/p-1)<=.01 and delta(e)<=2.2/48 if depth else None
                drift=delta(e+round((original['bmid']-e)/p)*p)*1440 if depth else None
                return dict(hit=hit,drift_min=drift,status=record['B']['status'],repeat=record['repeat'],
                            morphology=record['vetoA'] and record['vetoB'])
            cases.append(dict(name=name,ppm=depth,fit=fit,baseline=classify(source,source),extended=classify(fit,measured)))
        print('checked',tic,file=sys.stderr,flush=True)
    assert len(cases)==15
    comparisons={}
    for arm in ['baseline','extended']:
        cases1=[q[arm] for q in cases if q['ppm']]
        same=[q[arm] for q in cases if q['baseline']['hit']]
        comparisons[arm]=dict(hits=sum(x['hit'] for x in cases1),repeated=sum(x['hit'] and x['repeat'] for x in cases1),
            controls=sum(x['status']=='CONTROL_ALERT' for x in cases1),original_hits=len(same),
            within_66min=sum(x['drift_min']<=66 for x in same),median_drift_original_hits=float(np.median([x['drift_min'] for x in same])),
            unmodified_controls=sum(q[arm]['status']=='CONTROL_ALERT' for q in cases if not q['ppm']))
    return dict(hosts=3,injected=12,unmodified=3,finite_trials=sum(q['fit']['finite'] for q in cases),
        summary=comparisons,cases=cases,fap=None)
if __name__=='__main__':print(json.dumps(run(Path(sys.argv[1])),indent=2,allow_nan=False))
