"""Conditional astrometric sensitivity and dilution. No physical source exclusions."""
import ast,json,sys,math,itertools,statistics
from pathlib import Path
import numpy as np
sys.path.insert(0,str(Path(__file__).resolve().parents[1]/'hunter-replay-741'))
from neighbors import R,N,load,models,apertures,position
if not __debug__: raise RuntimeError('Assertions required')
def unit(a,d):
    a,d=map(math.radians,(a,d))
    c,s,C,S=math.cos(a),math.sin(a),math.cos(d),math.sin(d)
    return np.array([[c*C,s*C,S],[-s,c,0],[-c*S,-s*S,C]])
def project(v,w):
    q=unit(w['CRVAL1'],w['CRVAL2'])@v
    assert q[0]>0
    pc=np.array([[w['PC1_1'],w['PC1_2']],[w['PC2_1'],w['PC2_2']]])
    return np.linalg.solve(pc,np.rad2deg(q[1:]/q[0])/[w['CDELT1'],w['CDELT2']])+[
        w['CRPIX1']-1+w['CRVAL1P'],w['CRPIX2']-1+w['CRVAL2P']]
def locations(s,geo,dt):
    missing=(geo['sector'],s['ordinal'])==(20,3)
    assert s['dr2'] and s['posFlag'] in ('gaia2','tmgaia2') and s['pmFlag']==('hsoy' if missing else 'gaia2')
    sig=np.array([s[k] for k in ('e_RA_orig','e_Dec_orig','e_pmRA','e_pmDEC')])
    assert np.isfinite(sig).all() and (sig>=0).all()
    base=unit(s['RA_orig'],s['Dec_orig'])
    def v(years,steps):
        x,y,a,b=sig*steps
        offset=np.deg2rad(np.array([x+years*(a+s['pmRA']),y+years*(b+s['pmDEC'])])/3600000.)
        return base[0]+offset@base[1:]
    # TIC J2000 closure is internal arithmetic consistency, not independent evidence.
    u=v(-15.5,0)
    err=float(np.linalg.norm(u/np.linalg.norm(u)-unit(s['ra'],s['dec'])[0])*180/math.pi*3600000)
    points=np.array([project(v(dt,z),geo['wcs_declared']) for z in [(0,)*4,*itertools.product((-3,3),repeat=4)]])
    orig=position(s,geo['wcs_declared'],dt)
    if missing:assert orig is None
    else:assert np.allclose(points[0],orig,rtol=0,atol=1e-8)
    return points,err
def run():
    code=(R/'prf-tail-astrometry-result-20261225/reproduce.py').read_text()
    expr=next(n for n in ast.parse(code).body if isinstance(n,ast.Assign) and
              isinstance(n.targets[0],ast.Name) and n.targets[0].id=='inputs')
    dataset=json.loads(ast.literal_eval(expr.value.args[0]))
    library=models()
    rows=[];summary=[];astro=[]
    for group in dataset:
        sec=group['sec']
        geo=load(N/f'sector{sec}-geometry.json')
        stars=group['arr']
        assert sec==geo['sector'] and [s['ordinal'] for s in stars]==list(range(len(stars)))
        dt=2000+(2457000+statistics.mean(geo['time_declared_btjd'])-2451545)/365.25-2015.5
        points=[]
        for s in stars:
            p,err=locations(s,geo,dt)
            points.append(p)
            astro.append(dict(sector=sec,ordinal=s['ordinal'],pm=s['pmFlag'],xy=p[0].tolist(),
                j2000_closure_mas=err,max_test_shift_pix=float(np.linalg.norm(p-p[0],axis=1).max())))
        depth=stars[0]['depth']
        assert all(s['depth']==depth and s['ratio']>0 for s in stars)
        for offset in (0,44):
            # For each source allow independent extrema. This overstates the physically
            # simultaneous freedom of the subpixel phases and response perturbations.
            a=np.array([[apertures(library,geo,q,offset) for q in p] for p in points])
            assert a.shape==(len(stars),17,5)
            f=np.array([s['ratio'] for s in stars])
            assert f[0]==1
            L=a[:,:,2].min(axis=1)*f
            U=a[:,:,3].max(axis=1)*f
            assert np.all((U>=L)&(L>=0)) and L[0]>0
            nominal=a[:,0,1]*f/(a[0,0,0]*depth)
            stress=U/(L[0]*depth)
            # Eclipse of a single star with other sources at their lower limits.
            one=U/(U+np.array([math.fsum(np.delete(L,i)) for i in range(len(stars))]))/depth
            allmax=math.fsum(U[1:])
            allratio=allmax/(allmax+L[0])/depth
            assert max(one[1:])<=allratio+1e-12 and np.all(one[1:]<=stress[1:]+1e-12)
            extra=(f-U)*a[:,:,4].max(axis=1)
            # Worst listed full-depth eclipses. For fraction >= c inside every
            # stamp, target >= cL0 and neighbors <= sum(U)+(1-c)*sum(extra).
            wing=math.fsum(extra[1:])
            required=(1-depth)*(allmax+wing)/(depth*L[0]+(1-depth)*wing)
            break_even=depth*L[0]/((1-depth)*allmax)
            if 0<required<1:
                z=allmax+(1-required)*wing
                assert math.isclose(z/(z+required*L[0]),depth,rel_tol=1e-10)
            summary.append(dict(sector=sec,offset=offset,n=len(stars)-1,undiluted_sum=sum(stress[1:]),
                single_max=max(one[1:]),joint=allratio,flux_factor_at_joint_one=break_even,
                capture_strictly_over=required if required<1 else None))
            for i,s in enumerate(stars[1:],1):
                rows.append(dict(sector=sec,ordinal=i,offset=offset,pm=s['pmFlag'],ratio=s['ratio'],
                    nominal_undiluted=nominal[i],stress_undiluted=stress[i],single_diluted=one[i],
                    required_eclipse_fraction=1/one[i] if one[i]>0 else None,extends_beyond=bool(extra[i]>0)))
    assert len(rows)==44 and len(astro)==25 and len({(r['sector'],r['ordinal'],r['offset']) for r in rows})==44
    assert sum(r['pm']=='hsoy' for r in rows)==2
    return dict(scope='CONDITIONAL_17_POSITIONS_81_PHASES_FIXED_FLUX_RATIOS',summary=summary,
                positions=astro,rows=rows,physical_exclusions=0,unresolved=22,nfpp=None)
if __name__=='__main__':
    out=run()
    print(json.dumps(out,indent=2,allow_nan=False))
