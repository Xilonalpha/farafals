"""Only the proposal changes. Use pinned conditional likelihood and exact label sum."""
from pathlib import Path
import math,sys,hashlib,contextlib,json,io
import numpy as np
from scipy.special import logit,expit,logsumexp
assert hashlib.sha256(Path(__file__).with_name('condition.py').read_bytes()).hexdigest()=='1b7008585e1b0004131444386cf8ebc0ba970ef3fac0923e9fdea65317779ecb'
import condition
if not __debug__:raise RuntimeError('Assertions required')
def train(v,f,evaluate,i,rng):
    # This adaptive population supplies centers only. Retain every training cost.
    path=[]
    prev=0.
    score=f[:,i]
    assert np.isfinite(score).any()
    for beta in (.001,.004,.015,.05,.16,.42,1.):
        mass=(beta-prev)*score
        w=np.exp(mass-logsumexp(mass))
        j=np.searchsorted(np.cumsum(w),(rng.random()+np.arange(512))/512)
        v,score=v[j].copy(),score[j].copy()
        accepted=[]
        for _ in range(2):
            a,b=rng.integers(512,size=(2,512))
            scale=rng.choice([.2,.65,1.1],(512,1))
            jitter=rng.choice([.00005,.0005,.005,.03],(512,1))
            trial=(v+scale*(v[a]-v[b])+jitter*rng.normal(size=v.shape))%1
            q=evaluate(trial)[:,i]
            keep=np.log(rng.random(512))<beta*(q-score)
            v[keep],score[keep]=trial[keep],q[keep]
            accepted.append(int(keep.sum()))
        path.append([beta,int(np.unique(j).size),*accepted,float(score.max())])
        prev=beta
    z=logit(v)
    assert np.isfinite(z).all()
    spread=np.maximum(.01,z.std(axis=0))
    components=[]
    for center in z[rng.choice(len(z),96,replace=False)]:
        near=np.argsort(np.sum(((z-center)/spread)**2,axis=1),kind='stable')[:32]
        cov=np.cov(z[near].T)+np.diag((.0001+.002*spread)**2)
        b=np.linalg.cholesky(cov)
        for width in (.55,1.65):components.append((center,b*width))
    return components,path

def sample(components,rng,n):
    v=rng.random((n,4))
    use=rng.random(n)>=.15
    j=rng.integers(len(components),size=use.sum())
    centers=np.array([p[0] for p in components])
    blocks=np.array([p[1] for p in components])
    v[use]=expit(centers[j]+np.einsum('ijk,ik->ij',blocks[j],rng.normal(size=(len(j),4))))
    assert np.all((v>0)&(v<1))
    u=logit(v)
    jac=-np.sum(np.log(v)+np.log1p(-v),axis=1)
    logq=np.full(n,np.log(.15))
    for m,b in components:
        x=(u-m)@np.linalg.inv(b).T
        logq=np.logaddexp(logq,math.log(.85/len(components))-2*math.log(2*math.pi)
            -np.log(np.diag(b)).sum()-.5*np.square(x).sum(axis=1)+jac)
    assert np.isfinite(logq).all() and (logq>=np.log(.15)).all()
    return v,logq

def ridge(rep,evaluate):
    a,b,c,d=np.random.SeedSequence([20261228,0x52494447,rep]).spawn(4)
    initial=np.random.default_rng(a).random((4096,4))
    f=evaluate(initial)
    mixture=[]
    traces=[]
    for i,seed in enumerate([b,c]):
        proposal,path=train(initial,f,evaluate,i,np.random.default_rng(seed))
        mixture+=proposal
        traces.append(path)
    v,lq=sample(mixture,np.random.default_rng(d),10240)
    values=evaluate(v)-lq[:,None]
    records=[]
    for y in values.T:
        item=condition.summary(y)
        assert item['logZ'] is not None
        w=np.exp(y-logsumexp(y))
        item.update(top10=float(np.sort(w)[-10:].sum()),mcse=float(w.std(ddof=1)*np.sqrt(len(w))),
                    peak_location=v[y.argmax()].tolist())
        item['local_diagnostics']=bool(item['concentration']>=100 and item['peak']<=.05 and
            item['mcse']<=.10 and item['top10']<=.25 and item['half'] is not None and
            abs(item['logZ']-item['half'])<=np.log(1.25))
        records.append(item)
    return dict(training=18432,evaluation=len(v),initial_finite=np.isfinite(f).sum(0).tolist(),
                pilot=traces,multiscale=records,uniform_mass=float(np.exp(-lq).mean()))

def tests():
    from scipy.stats import multivariate_normal
    rng=np.random.default_rng(42)
    m=np.array([1.,-.8,.25,-.25])
    b=np.diag([1.,1.4,.4,.7])
    b[1,0]=.8
    v,q=sample([(m,b)],rng,4096)
    ref=.15+.85*multivariate_normal.pdf(logit(v),mean=m,cov=b@b.T)/np.prod(v*(1-v),axis=1)
    np.testing.assert_allclose(np.exp(q),ref,rtol=2e-13)
    def synthetic(v):
        x,y=v[:,:2].T
        return np.column_stack([np.where(x>.7,np.log(1+x),-np.inf),
            np.where(abs(x-y)<.02,-10000.,-np.inf)])
    for i in [31,32]:
        result=ridge(i,synthetic)
        u,w=result['multiscale']
        vals=[result['uniform_mass'],np.exp(u['logZ']),np.exp(w['logZ']+10000)]
        np.testing.assert_allclose(vals,[1.,.555,.0396],rtol=.1)
        print('RIDGE_TEST',i,vals)

if __name__=='__main__':
    if sys.argv[1:]==['physical']:
        # Run in a separate interpreter. All likelihood and normalization code is unchanged.
        with contextlib.redirect_stdout(io.StringIO()),contextlib.redirect_stderr(io.StringIO()):
            condition.importance=ridge
            out=condition.physical(True)
        for r in out['records']:r['ridge']=r.pop('multiscale')
        agg=out['aggregate']
        agg['ridge']=agg.pop('multiscale')
        print('DEB_RIDGE '+json.dumps(out,separators=(',',':'),allow_nan=False))
    else:tests()
