"""Paired development diagnostics. No change to decision thresholds or removal of events."""
import re,sys,math,json,collections
from pathlib import Path
import numpy as np
from verify import root,fits,flatten,read,H,raw
from physical import sector
old=root.parent/'hunter-completion-8d86'
def innovations(path,archive):
    clocks={str(q['tic']):q['external'] for q in read(old/'KNOWN.json')}
    prior=(old/'transfer.txt').read_text().splitlines()
    result=[]
    for line in path.read_text().splitlines():
        word,*terms=line.split()
        if word=='HOST':
            tic=terms[0]
            idx=prior.index(line)
            bobs=list(map(float,prior[idx+1].split()[4:6]))
            flagged=int(prior[idx+2].split('flagged=')[1])
            if tic in clocks:
                q=clocks[tic]
                p,e,h=[q[k] for k in ('periodDays','epochBtjd','durationHours')]
            else:
                r=archive/'pairs'/f'{tic}-0-0.0.json'
                assert H(raw(r))==next(s['sha256'] for s in read(old/'PAIRS.json')['cases'] if s['id']==r.stem)
                q=read(r)['diagnostics']['K']
                p,e,h=[q[k] for k in ('p','t','h')]
            row=dict(tic=tic,prior_flags=flagged,external_clock=tic in clocks,period=p,epoch=e,hours=h)
            result.append(row)
        elif word=='HYPER':row['noise']=list(map(float,terms))
        elif word=='SERIES':
            side=terms[0]
            data=[]
        elif word=='INNOV':data.append(list(map(float,terms)))
        elif word=='METRIC':
            t,v,d,err,y=np.array(data).T
            assert np.isfinite(data).all() and (d>0).all() and np.all(np.diff(t)>0)
            z=v/np.sqrt(d)
            i=int(np.argmax(abs(z)))
            score=float(v@v/(len(v)-2))
            ref=[float(a.split('=')[1].strip(',)')) for a in terms]
            assert np.allclose([score,abs(z[i])],ref,rtol=1e-13,atol=0)
            if side=='B':assert ref==bobs
            dt=t-e
            dist=abs(dt-p*np.rint(dt/p))
            inside=dist<=h/48
            # A diagnostic exclusion does not refit either the mean or covariance.
            valid=np.diff(t)<2*np.median(np.diff(t))
            row[side]=dict(n=len(t),energy=score,variance=sum(d)/(len(d)-2),
                median_abs_z=float(np.median(abs(z))),lag1=float(np.corrcoef(z[:-1][valid],z[1:][valid])[0,1]),
                extreme=float(z[i]),btjd=float(t[i]),extreme_inside=bool(inside[i]),offset_h=float(dist[i]*24),
                outside_max=float(abs(z[~inside]).max()),fraction_inside=float(inside.mean()),
                energy_share_inside=float(np.square(v[inside]).sum()/(v@v)),
                outside_energy_per_residual_df=float(np.square(v[~inside]).sum()/d[~inside].sum()),
                negative4=int((z<-4).sum()),positive4=int((z>4).sum()),median_formal_ppm=float(np.median(err)*1e6))
        else:raise ValueError(word)
    assert len(result)==6 and sum(q['B']['n']+q['A']['n'] for q in result)==38083-36
    return result
def events(b,box,phase):
    t,y,s=b
    p=box['periodDays']
    x=(t-box['epochBtjd']-p*phase)/p
    epoch=np.floor(x+.5)
    half=box['durationHours']/(48*p)
    inside=(x-epoch>=-half)&(x-epoch<half)
    outside=~inside
    def middle(x):return np.partition(x,len(x)//2)[len(x)//2]
    base=middle(y[outside])
    noise=1.4826*middle(abs(y[outside]-base))
    dev=np.clip(y-base,-4*noise,4*noise)
    link=outside[:-1]&outside[1:]&(np.diff(t)<=2*np.median(np.diff(t)))
    u,v=dev[:-1][link],dev[1:][link]
    power=np.sum(u*u+v*v)
    rho=np.clip(np.sum(2*u*v)/power,0,1) if power>0 and len(u)>=20 else 0
    table=[[],[],[],[]]
    for j in np.unique(epoch[inside]):
        use=inside&(epoch==j)
        m=int(use.sum())
        if m<2:continue
        lags=np.arange(1,m)
        corr=1+2*np.sum((1-lags/m)*np.power(rho,lags))
        drop=base-y[use]
        threshold=np.maximum(2*s[use],.25*box['depthPpm']/1e6*(1+base))
        z=drop.sum()/np.sqrt(np.sum(np.maximum(s[use],noise)**2)*corr)
        table[2*int((drop>=threshold).sum()>=2)+int(z>=3)].append(int(j))
    assert (sum(map(len,table)),len(table[-1]))==sector(b,box,phase)
    return table
def inspect(out):
    groups=collections.defaultdict(list)
    for line in (root/'public.txt').read_text().splitlines():
        r=line.split()
        groups[int(r[0])].append(r[:4])
    total={};detail=[]
    for tic,rows in sorted(groups.items()):
        if len(rows)<3:continue
        obs=fits(rows[-1])[0]
        base=flatten(obs,None)
        for ppm in (50,100,150,250):
            q=read(out/'multi'/f'{tic}-{ppm}-one.json')
            p,t=q['pInjected'],q['trueEpoch']
            b=flatten(obs,dict(period=p,center=t,hours=2.2,ppm=ppm))
            box=dict(periodDays=p,epochBtjd=t,durationHours=2.2,depthPpm=ppm)
            actual=events(b,box,0)
            assert q['oracleBEvents']['supported']==len(actual[-1])
            controls=[events(b,box,ph)[-1] for ph in (.25,.5,.75)]
            baseline=[events(base,box,ph)[-1] for ph in (.25,.5,.75)]
            assert [len(v) for v in controls]==[c['hits'] for c in q['oracleBEvents']['controls']]
            before=set((j,k) for j,c in enumerate(baseline) for k in c)
            after=set((j,k) for j,c in enumerate(controls) for k in c)
            detail.append(dict(tic=tic,ppm=ppm,counts=list(map(len,actual)),control_hits=len(after),
              control_preexisting=len(before&after),formal_ppm=float(np.median(b[2])*1e6),
              control_alert=bool(after),preexisting_alert=bool(before&after)))
    for d in (50,100,150,250):
        rows=[q for q in detail if q['ppm']==d]
        total[d]=dict(counts=np.sum([q['counts'] for q in rows],axis=0).tolist(),
            **{k:sum(q[k] for q in rows) for k in ('control_alert','preexisting_alert','control_hits','control_preexisting')})
    assert len(detail)==28
    return dict(order=['neither','integrated_only','two_points_only','both'],by_depth=total,rows=detail)
if __name__=='__main__':
    out,archive=map(Path,sys.argv[1:])
    print(json.dumps(dict(noise=innovations(out/'innovations.txt',archive),known_template=inspect(out)),indent=2,allow_nan=False))
