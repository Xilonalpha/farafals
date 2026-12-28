"""Paired prediction of error contrasts. Only the six published development pairs."""
import sys,json,collections,math
from pathlib import Path
import numpy as np
from auxiliary import read,here,last,groups,table
from detector import H
if not __debug__:raise RuntimeError('Assertions required')
def transform(t,e,flux,shape,noise):
    amp,tau,jitter=noise
    design=np.column_stack([np.ones(len(t)),(t-t[0])/np.ptp(t)])
    m=np.column_stack([design,flux-flux[0],shape])
    state=np.zeros(4)
    var=amp*amp
    logdet=0.
    for i,dt in enumerate(np.diff(t,prepend=t[0])):
        rate=dt/tau
        decay=math.exp(-rate)
        var=var*decay*decay-amp*amp*math.expm1(-2*rate)
        state*=decay
        w=e[i]**2+jitter*jitter
        v=var+w
        residual=m[i]-state
        state+=var/v*residual
        var=var*w/v
        m[i]=residual/math.sqrt(v)
        logdet+=math.log(v)
    # Restricted determinant relative to a fixed orthonormal contrast basis.
    X=m[:,:2]
    q,r=np.linalg.qr(X,mode='reduced')
    assert np.min(np.abs(np.diag(r)))>0
    restricted=logdet+2*np.log(abs(np.diag(r))).sum()-np.linalg.slogdet(design.T@design)[1]
    obs,pred=(m[:,2:]-q@(q.T@m[:,2:])).T
    return obs,pred,1.-np.sum(q*q,axis=1),float(restricted),logdet

def evaluate(record,depth,info):
    y,x,diag,restricted,_=record
    assert info>0
    n=len(x)-2
    r=y-depth*x
    energy=float(r@r-(x@r)**2/(info+x@x))
    logdet=float(restricted+np.log1p(x@x/info))
    student=r/np.sqrt(diag+x*x/info)
    z=int(np.argmax(abs(student)))
    return dict(energy=energy/n,log_density_per_df=-.5*(math.log(2*math.pi)+(energy+logdet)/n),
        extreme=float(student[z]),index=z,variance_inflation=float(x@x/info))

def tests():
    rng=np.random.default_rng(411)
    t=np.cumsum(rng.uniform(.005,.1,37))
    s=rng.uniform(.02,.06,len(t))
    y=rng.normal(size=len(t))
    u=rng.normal(size=len(t))
    design=np.column_stack([np.ones(len(t)),t])
    basis=np.linalg.qr(design,mode='complete')[0][:,2:]
    for amp in (0.,.04):
        for info in (12.,1e4,np.inf):
            noise=amp,.42,.001
            record=transform(t,s,y,u,noise)
            q=evaluate(record,.05,info)
            c=amp**2*np.exp(-abs(t[:,None]-t)/.42)+np.diag(s*s+.001**2)+np.outer(u,u)/info
            d=basis.T@c@basis
            target=basis.T@(y-u*.05)
            val=target@np.linalg.solve(d,target)
            ll=-.5*(val+np.linalg.slogdet(d)[1]+35*np.log(2*np.pi))
            np.testing.assert_allclose([val,ll],[35*q['energy'],35*q['log_density_per_df']],rtol=1e-12)

def inputs(row,group,source):
    tab,_=table(source)
    t,v,leverage,error,flux=np.array(group).T
    time=tab['TIME']
    dt=time[:,None]-row['epoch']+(np.arange(11)-5)*120/(86400*11)
    u=2*abs(dt-row['period']*np.rint(dt/row['period']))*24/row['hours']
    response=-np.clip((1.-u)/.30,0.,1.).mean(1)
    bins=groups(time)
    stamp=np.array([np.add.accumulate(time[b])[-1]/len(time[b]) for b in bins])
    shape=np.array([response[b].mean() for b in bins])[np.searchsorted(stamp,t)]
    assert np.array_equal(stamp[np.searchsorted(stamp,t)],t)
    before=transform(t,error,flux,shape,row['noise'])
    np.testing.assert_allclose(before[0],v,atol=2e-11,rtol=0.)
    np.testing.assert_allclose(before[2],leverage,atol=2e-11,rtol=0.)
    return (t,error,flux,shape),before
def fit(r):
    y,x=r[:2]
    info=x@x
    assert np.isfinite(info) and info>0
    return float((y@x)/info),float(info)
def run(out,ref):
    tests()
    data=collections.defaultdict(list)
    for line in (out/'innovations.txt').read_text().splitlines():
        word,*r=line.split()
        if word=='HOST':tic=r[0]
        if word=='SERIES':lane=r[0]
        if word=='INNOV' and (lane=='A' or ref):data[tic,lane].append(list(map(float,r)))
    tab=[l.split() for l in (last/'pairs.txt').read_text().splitlines()]
    targets=read(here/'LOSSES.json')['noise']
    assert len(targets)==6
    learned=[]
    lines=[]
    for i,row in enumerate(targets):
        tic=row['tic']
        assert tab[2*i][0]==tab[2*i+1][0]==tic
        A,base=inputs(row,data[tic,'A'],tab[2*i])
        p=fit(base)
        t,s,y,x=A
        corrected=y-p[0]*x
        lines.extend(f'{tic} {a} {b} {c} {d}\n' for a,b,c,d in zip(t,s,y,corrected,strict=True))
        learned.append((A,base,p,corrected))
    text=''.join(lines)
    if ref is None:return text
    assert H(text.encode())==ref['trainingSha256']
    result=[]
    for i,(row,(A,base,p,corrected)) in enumerate(zip(targets,learned,strict=True)):
        tic=row['tic']
        control,new=ref['A'][tic]
        assert control[:3]==row['noise'] and control[-1]==new[-1]==len(A[0])
        noise=new[:3]
        second=transform(*A,noise)
        refit=fit(second)
        for arm,r,sig in [(control,base,base[0]),(new,second,second[0]-p[0]*second[1])]:
            ll=-.5*(sig@sig+r[4]+len(sig)*math.log(2*math.pi))
            assert abs(ll-arm[3])<1e-7
        B,baseline=inputs(row,data[tic,'B'],tab[2*i+1])
        measures=[]
        for r,(depth,info) in [(baseline,(0.,math.inf)),(baseline,p),(transform(*B,noise),refit)]:
            v=evaluate(r,depth,info)
            # Adjacent retained points only, not across larger gaps.
            use=np.diff(B[0])<2*np.median(np.diff(B[0]))
            z=(r[0]-depth*r[1])/np.sqrt(r[2]+r[1]**2/info)
            v.update(btjd=float(B[0][v.pop('index')]),lag1=float(np.corrcoef(z[:-1][use],z[1:][use])[0,1]))
            measures.append(v)
        for key in ('energy','extreme'):
            assert math.isclose(measures[0][key],row['B'][key],abs_tol=1e-10)
        assert not control[-2]
        result.append(dict(tic=tic,external_clock=row['external_clock'],flags=row['prior_flags'],
            depth_A_ppm=[p[0]*1e6,refit[0]*1e6],refit_boundary=new[-2],measurements=measures))
    return json.dumps(dict(scope='Conditional forward prediction, no new nulls',dense_checks=6,
        order=['original','with_signal','refit_A_with_signal'],cases=result),allow_nan=False,indent=2)+'\n'
if __name__=='__main__':sys.stdout.write(run(Path(sys.argv[1]),None if sys.argv[2]=='train' else read(Path(sys.argv[2]))))
