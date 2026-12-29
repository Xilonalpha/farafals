"""Ordinary DEB only. Exact finite marginal, conditional inclination, two secondary treatments."""
import sys,math,time,io,contextlib,json
from pathlib import Path
import numpy as np
from scipy.special import ndtr,ndtri,logsumexp
from scipy.stats import qmc
if not __debug__:raise RuntimeError('Assertions required')
def net(n,d,seed):
    assert n==1<<(n.bit_length()-1)
    return qmc.Sobol(d,scramble=True,seed=seed).random_base2(n.bit_length()-1)

def propose(pilot,scores,n,seed):
    # Fixed positive uniform mass, equal coverage of both secondary treatments.
    mu=np.concatenate([pilot[np.argsort(-s,kind='stable')[:16]] for s in scores.T])
    mu=np.repeat(mu,2,axis=0)
    scale=np.tile([[.004,.06,.06,.06],[.025,.12,.12,.12]],(len(mu)//2,1))
    u=net(n,5,seed)
    x=u[:,1:].copy()
    i=np.floor((u[:,0]-.2)*len(mu)/.8).astype(int)
    use=i>=0
    lower=ndtr(-mu/scale)
    norm=ndtr((1-mu)/scale)-lower
    j=i[use]
    x[use]=mu[j]+scale[j]*ndtri(lower[j]+norm[j]*x[use])
    assert np.isfinite(x).all() and (x>=0).all() and (x<1).all()
    density=np.zeros(n)
    for m,s,z in zip(mu,scale,norm):
        density+=np.exp(-.5*np.square((x-m)/s).sum(axis=1))/((2*np.pi)**2*np.prod(s*z))
    return x,.2+.8*density/len(mu)

def summary(y):
    assert not np.isnan(y).any() and not np.isposinf(y).any()
    z=logsumexp(y)
    if not np.isfinite(z):return dict(logZ=None,finite=0)
    w=np.exp(y-z)
    h=logsumexp(y[:len(y)//2])-np.log(len(y)//2)
    assert abs(w.sum()-1)<1e-10
    return dict(logZ=float(z-np.log(len(y))),half=float(h) if np.isfinite(h) else None,
                concentration=float(1/(w@w)),peak=float(w.max()),finite=int(np.isfinite(y).sum()))

def tests():
    x=net(4096,4,4096)
    y=-np.square(x-.5).sum(axis=1)
    v,d=propose(x,np.column_stack([y,y]),16384,16385)
    assert (d>=.2).all() and abs((1/d).mean()-1)<.04
    a=x[:,0]
    # Integral of cos(i)^2 over [0,0.2] under the grazing transformation.
    assert abs((.6*a*a*(.2*(1-a**3))**2).mean()-.2**3/3)<1e-7
    assert summary(np.full(512,-np.inf))['logZ'] is None
    assert abs(summary(np.log(np.array([1.,2.,3.,4.]))-1e4)['logZ']+1e4-np.log(2.5))<1e-10
    test=importance(100,lambda x:np.column_stack([np.log1p(x[:,0]),np.log1p(2*x[:,1])]))
    assert np.allclose([np.exp(r['logZ']) for r in test['multiscale']],[1.5,2],rtol=.05,atol=0)
    print('PASS conditional Jacobian, truncated mixture, mass, structural zero, log scale')
def mixture(positions,logscore,n,rng,stage):
    # A narrow high-likelihood ridge may carry little mass. Keep both steep
    # local centres and diffuse support in every generation, including evaluation.
    scales=np.array([[.014,.08,.08,.08],[.003,.022,.025,.023],[.0007,.008,.006,.008],[.00018,.002,.001,.002]])
    scales=scales[:stage]
    centers=[]
    for score in logscore.T:
        assert np.isfinite(score).sum()>=16
        selected=[]
        for i in np.argsort(-score,kind='stable'):
            if not np.isfinite(score[i]):break
            if selected and np.min(np.linalg.norm((np.array(selected)-positions[i])/scales[-1],axis=1))<.8:continue
            selected.append(positions[i])
            if len(selected)==16:break
        assert selected
        centers.extend(selected[i%len(selected)] for i in range(16))
    mu=np.repeat(centers,len(scales),axis=0)
    s=np.tile(scales,(len(centers),1))
    u=rng.random((n,5))
    i=np.floor((u[:,0]-.15)*len(mu)/.85).astype(int)
    use=i>=0
    j=i[use]
    x=u[:,1:].copy()
    a=ndtr(-mu/s)
    z=ndtr((1-mu)/s)-a
    x[use]=mu[j]+s[j]*ndtri(a[j]+z[j]*x[use])
    assert np.isfinite(x).all() and (x>=0).all() and (x<1).all()
    density=np.zeros(n)
    for m,h,c in zip(mu,s,z):
        density+=np.exp(-.5*np.square((x-m)/h).sum(axis=1))/((2*np.pi)**2*np.prod(h*c))
    return x,.15+.85*density/len(mu)

def importance(rep,evaluate):
    rng=np.random.default_rng([20261228,7115,rep])
    pilot=net(4096,4,31145+rep)
    scores=evaluate(pilot)
    peaks=[scores.max(0).tolist()]
    for stage in range(1,4):
        v,_=mixture(pilot,scores,4096,rng,stage)
        pilot=np.concatenate((pilot,v))
        scores=np.concatenate((scores,evaluate(v)))
        peaks.append(scores.max(0).tolist())
    # Freeze proposal before drawing independent final samples. Training rows
    # never contribute to the integral. No self-normalization by proposal mass.
    v,density=mixture(pilot,scores,12288,rng,4)
    val=evaluate(v)-np.log(density[:,None])
    result=[]
    for y in val.T:
        record=summary(y)
        weights=np.exp(y-logsumexp(y))
        record.update(top10=float(np.sort(weights)[-10:].sum()),
            mcse=float(weights.std(ddof=1)/np.sqrt(len(weights))/weights.mean()),
            peak_location=v[y.argmax()].tolist())
        record['local_diagnostics']=bool(record['concentration']>=100 and record['peak']<=.05 and
            record['mcse']<=.10 and record['top10']<=.25 and record['half'] is not None and
            abs(record['logZ']-record['half'])<=np.log(1.25))
        result.append(record)
    return dict(training=len(pilot),evaluation=len(v),pilot_peaks=peaks,multiscale=result,uniform_mass=float((1/density).mean()))

def physical(adaptive=False):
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
    p,ms,rs=map(float,(bound['P_orb'],bound['M_s'],bound['R_s']))
    tm=ml.trilegal_results(bound['trilegal_fname'],bound['Tmag'])[0]
    assert len(tm)==353 and bound['contrast_curve_file'] is None
    c=10**((bound['Tmag']-tm[:-1])/2.5)
    comp=c/(1+c)
    c=comp/(1-comp)
    prior=np.where(2.5*np.log10(c)>0,-np.inf,min(0.,np.log((353/.1)*(1/3600)**2*2.2**2)))
    y,sigma=1-np.asarray(bound['flux']),float(bound['sigma'])
    assert y.ndim==1 and sigma>0 and np.isfinite(y).all()
    probe=net(512,5,333)
    original=transform.evaluate(code,ml,bound,probe)
    u1,u2=original[-2:]
    assert original[8]==353 and np.isfinite([u1,u2]).all()
    assert np.array_equal(prior[original[6]],original[7])
    counter=[0,0]
    def batch(x,check=False):
        n=len(x)
        q=ml.sample_q(x[:,1].copy(),ms)
        e=transform.eccentricity_from_uniform(x[:,2],p)
        w=ml.sample_w(x[:,3].copy())
        m=q*ms
        r,_=ml.stellar_relations(m,np.full(n,rs),np.full(n,bound['Teff']))
        fr=ml.flux_relation(m)/(ml.flux_relation(m)+ml.flux_relation(np.array([ms])))
        a=((ml.G*(ms+m)*ml.Msun)/(4*np.pi**2)*(p*86400)**2)**(1/3)
        rad=r*ml.Rsun+rs*ml.Rsun
        pt=rad/a*((1+e*np.sin(w*np.pi/180))/(1-e**2))
        assert np.isfinite(pt).all() and (pt>0).all()
        live=(q<.95)&(rad<=a*(1-e))&(pt<=1)
        cos=np.where(live,pt*(1-x[:,0]**3),.5)
        u=1-cos if ascending else cos
        inc=ml.sample_inc(u.copy())
        assert np.allclose(np.cos(np.deg2rad(inc)),cos,atol=2e-15,rtol=0)
        jac=3*pt*x[:,0]**2
        k=int(live.sum())
        assert k>1 and (jac>0).all()
        counter[0]+=n
        counter[1]+=k
        model,sec=ll.simulate_EB_transit_p(bound['time'],r[live],fr[live],np.full(k,p),
            inc[live].copy(),a[live],np.full(k,rs),np.full(k,u1),np.full(k,u2),e[live],w[live],
            np.zeros(k),False,bound['exptime'],bound['nsamples'])
        assert model.shape==(k,len(y)) and sec.shape==(k,1) and np.isfinite(model).all() and np.isfinite(sec).all()
        z=1/(1+(1-fr[live,None])*c[None,:])
        d=1-model
        chi=(y@y-2*(d@y)[:,None]*z+(d*d).sum(axis=1)[:,None]*z**2)/sigma**2
        if adaptive:
            # Literal published order, including division before summation.
            # No cancellation via expanded quadratic in the high-chi tails.
            fb=fr[live,None]/(1-fr[live,None])
            dilute=c[None,:]/(1+fb)
            secondary=1-((1-sec)+dilute)/(1+dilute)
            for start in range(0,352,16):
                sl=slice(start,start+16)
                ratio=dilute[:,sl,None]
                prediction=(model[:,None,:]+ratio)/(1+ratio)
                chi[:,sl]=np.sum((bound['flux']-prediction)**2/sigma**2,axis=2)
        else:
            secondary=sec*z
        assert np.isfinite(chi).all() and chi.min()>=0
        base=-.5*np.log(2*np.pi)-np.log(sigma)-.5*chi+prior
        result=np.full((n,2),-np.inf)
        parity_checks=[]
        for i,logv in enumerate((np.where(secondary<1.5*sigma,base,-np.inf),base)):
            result[live,i]=logsumexp(logv,axis=1)-np.log(352)+np.log(jac[live])
            if check:
                ids=np.arange(n)%352
                unit=np.column_stack([u,x[:,1:],(ids+.5)/352])
                ctx=contextlib.nullcontext() if i==0 else scoped_unobserved_likelihoods(ll,ml,scope)
                with ctx:
                    ref=transform.evaluate(code,ml,bound,unit)
                v=np.full(n,-np.inf)
                v[live]=logv[np.arange(k),ids[live]]
                finite=np.isfinite(v)
                assert np.array_equal(finite,np.isfinite(ref[0])) and finite.any()
                diff=np.abs(v[finite]-ref[0][finite])
                assert np.allclose(v,ref[0],rtol=1e-12,atol=1e-8)
                if adaptive:assert diff.max()<=transform.ATOL
                parity_checks.append(dict(finite=int(finite.sum()),rows=n,max_abs=float(diff.max()),
                    max_relative=float((diff/np.maximum(np.abs(v[finite]),1)).max())))
        return parity_checks if check else result
    checks=batch(net(1024,4,4519),True)
    def evaluate(x):
        return np.concatenate([batch(a) for a in np.split(x,len(x)//512)])
    records=[]
    for rep in range(4):
        start=time.monotonic()
        counter[:]=[0,0]
        if adaptive:
            res=importance(rep,evaluate)
            assert counter[0]==28672 and counter[0]<=runner.MODEL_ROW_BUDGET and time.monotonic()-start<runner.ARM_WALL_LIMIT
            records.append(dict(rep=rep,proposed=counter[0],models=counter[1],label_terms=352*counter[1],**res))
            continue
        direct=evaluate(net(8192,4,9811+rep))
        pilot=net(4096,4,7381+rep)
        scores=evaluate(pilot)
        x,density=propose(pilot,scores,16384,5317+rep)
        defensive=evaluate(x)-np.log(density[:,None])
        assert counter[0]==28672 and counter[0]<=runner.MODEL_ROW_BUDGET and time.monotonic()-start<runner.ARM_WALL_LIMIT
        records.append(dict(rep=rep,proposed=counter[0],models=counter[1],uniform_mass=float((1/density).mean()),
            direct=list(map(summary,direct.T)),defensive=list(map(summary,defensive.T))))
    rp.require_model_offline()
    assert rp.validate_inputs()==archive_manifest
    assert all(runner.sha((package/p).read_bytes())==h for p,h in rp.PACKAGE_PINS.items())
    aggregate={}
    for arm in (['multiscale'] if adaptive else ['direct','defensive']):
        values=np.array([[z['logZ'] for z in rec[arm]] for rec in records])
        assert np.isfinite(values).all()
        rel=np.exp(values-values.max(axis=0))
        aggregate[arm]=dict(log_spread=np.ptp(values,axis=0).tolist(),
            replicate_relative_se=(rel.std(axis=0,ddof=1)/2/rel.mean(axis=0)).tolist(),
            contrast_spread=float(np.ptp(values[:,1]-values[:,0])))
    return dict(order=['legacy','unobserved'],scenario='ordinary_DEB',prior_count=353,marginal_labels=352,
        parity=checks,records=records,aggregate=aggregate,fpp=None,selected=False)

if __name__=='__main__':
    if sys.argv[1:] in (['physical'],['multiscale']):
        with contextlib.redirect_stdout(io.StringIO()),contextlib.redirect_stderr(io.StringIO()):
            result=physical(sys.argv[1:]==['multiscale'])
        print('DEB_CONDITIONAL '+json.dumps(result,allow_nan=False,separators=(',',':')))
    else:tests()
