"""Ordinary DEB raw evidence only. No scientific posterior and no draws from protected data."""
from pathlib import Path
import math, json, sys, contextlib, io
import numpy as np

def design(rep,ascending=True):
    # Each half is a complete unbiased stratified estimate on its own.
    rng=np.random.default_rng([20261227,0x444542,0x534C48,rep])
    batches=[]
    for half in range(2):
        blocks=[]
        for lo,hi,n in [(0.,.125,36),(.125,.375,6),(.375,1.,4)]:
            # One Latin hypercube per companion and inclination stratum.
            shape=(352,n,4)
            ranks=np.argsort(rng.random(shape),axis=1)
            u=(ranks+rng.random(shape))/n
            c=lo+(hi-lo)*u[:,:,0]
            u[:,:,0]=np.minimum(1-c,np.nextafter(1.,0.)) if ascending else c
            # The pinned physical integrand accesses the discrete label only.
            ids=(np.arange(352)[:,None]+.5)/352
            data=np.empty((352,n,6))
            data[:,:,:4]=u
            data[:,:,4]=ids
            data[:,:,5]=(hi-lo)/(352*n)/2
            blocks.append(data.reshape(-1,6))
        batches.append(np.concatenate(blocks))
    x=np.concatenate(batches)
    if not(np.all((x[:,:5]>=0)&(x[:,:5]<1)) and x.shape==(32384,6) and
           np.isclose(x[:,5].sum(),1,rtol=0,atol=1e-14)):raise ValueError('bad design')
    return x[:,:5],x[:,5]

def reduce_log(loglik,w):
    if (loglik.shape!=w.shape or np.isnan(loglik).any() or np.isposinf(loglik).any() or
        not np.isfinite(w).all() or not (w>0).all() or abs(float(w.sum())-1)>1e-12):
        raise ValueError('invalid mass')
    def avg(v):
        m=float(v.max())
        return m+math.log(math.fsum(np.exp(v-m))) if math.isfinite(m) else None
    x=loglik+np.log(w)
    z=avg(x)
    h=avg(x[:len(x)//2]+math.log(2))
    if z is None:return dict(logz=None,first_half=h,complete=False)
    weights=np.exp(x-x.max())
    weights/=math.fsum(weights)
    return dict(logz=z,first_half=h,complete=True,concentration_ess=float(1/(weights@weights)),
        peak=float(weights.max()),top10=float(np.sort(weights)[-10:].sum()),
        half_stable=h is not None and abs(z-h)<=math.log(1.25))

def estimate(counter,rep,ascending):
    u,w=design(rep,ascending)
    values=np.concatenate([counter(row) for row in np.array_split(u,46)])
    return reduce_log(values,w)

def tests():
    from scipy.special import logsumexp
    for positive in (False,True):
        for rep in range(4):
            u,w=design(rep,positive)
            idx=(u[:,4]*352).astype(int)
            assert np.allclose(np.bincount(idx,weights=w),1/352,rtol=0,atol=1e-16)
            assert np.all(np.bincount(idx)==92)
            c=1-u[:,0] if positive else u[:,0]
            for l,r,target in [(0,.125,36),(.125,.375,6),(.375,1.,4)]:
                sel=(c>=l)&(c<r)
                assert np.all(np.bincount(idx[sel])==2*target)
                assert abs(w[sel].sum()-(r-l))<1e-14
            f=(idx+1.)*np.where(c<.125,3.,np.where(c<.375,0.,.001))
            with np.errstate(divide='ignore'):y=np.log(f)
            z=reduce_log(y,w)
            exact=math.log(176.5*(.125*3+.625*.001))
            assert abs(z['logz']-exact)<1e-13 and abs(z['first_half']-exact)<1e-13
            assert abs(z['logz']-logsumexp(y,b=w))<1e-13
            assert abs(reduce_log(y-1e4,w)['logz']+1e4-exact)<1e-10
            assert not reduce_log(np.full_like(w,-np.inf),w)['complete']
            for bad in (np.nan,np.inf):
                try:reduce_log(np.full_like(w,bad),w)
                except ValueError:pass
                else:raise AssertionError
    return 'PASS 8 designs, prior masses, labels, two half designs, analytic discontinuity, log shifts, zero and invalid support'

def physical():
    sys.path.insert(0,str(Path(__file__).resolve().parents[1]/'deb-estimator-physical-comparison-v1'))
    import run_physical as runner
    rp,parity=runner.rp,runner.parity
    import run_convergence as cv
    runner.verified_parity()
    assert runner.sha((runner.CONVERGENCE/'run_convergence.py').read_bytes())==parity.CONVERGENCE_SOURCE_SHA
    factory,_=cv.verified_fixture_factory()
    _,execute,_,archive_manifest,package,Coverage,_,ml=factory()
    rp.STAGE='IMPORT_DEB_PARITY'
    import triceratops.likelihoods as ll
    from secondary_gate import scoped_unobserved_likelihoods
    import deb_transform as transform
    rp.STAGE='PINNED_PACKAGE_VALIDATION'
    assert runner.sha((package/'_numerics.py').read_bytes())==cv.NUMERICS_SHA
    code=transform.extracted_code(package/'marginal_likelihoods.py')
    rp.STAGE='BIND_ARCHIVED_ARGUMENTS'
    bound=parity.bind_archived_call(execute,ml,np)
    scope=Coverage('UNOBSERVED_SECONDARY_INPUT',rp.EXPECTED_SHA[f'{rp.TIC}/bins.tsv'])
    rp.STAGE='PHYSICAL_COMPARISON'
    angles=ml.sample_inc(np.array([.001,.999]))
    assert np.isfinite(angles).all() and angles[0]!=angles[1]
    ascending=bool(angles[1]>angles[0])
    records=[]
    for rep in range(4):
        for mode in ('legacy','unobserved'):
            ctx=contextlib.nullcontext() if mode=='legacy' else scoped_unobserved_likelihoods(ll,ml,scope)
            with ctx:
                counter=runner.PhysicalCounter(np,transform,code,ml,bound)
                f,g=ml.lnL_EB_p,ml.lnL_EB_twin_p
                ml.lnL_EB_p=counter.observe(f,0)
                ml.lnL_EB_twin_p=counter.observe(g,1)
                try:r=estimate(counter,rep,ascending)
                finally:ml.lnL_EB_p,ml.lnL_EB_twin_p=f,g
            assert counter.requested==counter.evaluated==32384 and not counter.expired()
            records.append(dict(rep=rep,mode=mode,**r,finite=counter.finite,rows=counter.requested,
                               forward=2*sum(counter.geometric_rows)))
    rp.require_model_offline()
    assert rp.validate_inputs()==archive_manifest
    assert all(runner.sha((package/p).read_bytes())==h for p,h in rp.PACKAGE_PINS.items())
    summary={}
    if all(r['complete'] for r in records):
        for mode in ('legacy','unobserved'):
            a=np.array([r['logz'] for r in records if r['mode']==mode])
            b=np.exp(a-a.max())
            summary[mode]=dict(spread=float(np.ptp(a)),replicate_mcse=float(b.std(ddof=1)/2/b.mean()))
        summary['contrast_spread']=float(np.ptp([r['logz']-l['logz'] for l,r in zip(records[::2],records[1::2])]))
    return dict(records=records,summary=summary,iid_diagnostics='NOT_APPLICABLE',fpp=None,selected=False)

if __name__=='__main__':
    if not __debug__:raise RuntimeError('Assertions required')
    if sys.argv[1:]==['physical']:
        with contextlib.redirect_stdout(io.StringIO()),contextlib.redirect_stderr(io.StringIO()):
            result=physical()
        print('DEB_STRATA_RESULT '+json.dumps(result,allow_nan=False,separators=(',',':')))
    else:print(tests())
