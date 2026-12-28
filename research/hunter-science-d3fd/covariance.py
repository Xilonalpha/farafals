"""DR2 covariance propagation and photometric sensitivity on 22 listed neighbours.
No physical exclusion and no probabilities. All bounds are conditional on input validity.
"""
import math,json,sys,itertools
from pathlib import Path
import numpy as np
from sources import sources
here=Path(__file__).resolve().parent
sys.path.insert(0,str(here.parent/'hunter-completion-8d86'))
from motion import unit,project,models,apertures,N,load
if not __debug__:raise RuntimeError('Assertions required')
keys=['ra','dec','parallax','pmra','pmdec']
def envelope(q,s,geo):
    star=s['star']
    assert q['source_id']==s['gaia']
    for k,j in [('ra','RA_orig'),('dec','Dec_orig')]:
        assert abs(float(q[k])-star[j])<1e-10
    missing=not q['parallax']
    assert missing==(star['pmFlag']=='hsoy')==(not q['pmra'] and not q['pmdec'])
    labels=keys[:2] if missing else keys
    if not missing:
        assert abs(float(q['pmra'])-star['pmRA'])<.001 and abs(float(q['pmdec'])-star['pmDEC'])<.001
        assert abs(float(q['parallax'])-s['parallax'])<.001
    sigma=np.array([float(q[k+'_error']) for k in labels])
    assert (sigma>0).all()
    corr=np.eye(len(labels))
    for j,k in itertools.combinations(range(len(labels)),2):
        corr[k,j]=corr[j,k]=float(q[labels[j]+'_'+labels[k]+'_corr'])
    assert np.linalg.eigvalsh(corr).min()>0
    cov=corr*np.outer(sigma,sigma)
    a,d=map(float,(q['ra'],q['dec']))
    basis=unit(a,d)
    times=2000+(2457000+np.array(geo['time_declared_btjd'])-2451545)/365.25-2015.5
    def coord(mas):
        return project(basis[0]+np.deg2rad(np.array(mas)/3600000.)@basis[1:],geo['wcs_declared'])
    inputs=[]
    for years in times:
        if missing:
            center=years*np.array([star['pmRA'],star['pmDEC']])
            # Unknown cross-correlation with HSOY. No assumed independent parallax.
            half=3*(sigma+abs(years)*np.array([star['e_pmRA'],star['e_pmDEC']]))+1.1*100
            inputs.extend([center-half,center+half])
        else:
            for px,py in itertools.product([-1.1,1.1],repeat=2):
                g=np.array([[1.,0.,px,years,0.],[0.,1.,py,0.,years]])
                mean=g@np.array([0.,0.,float(q['parallax']),float(q['pmra']),float(q['pmdec'])])
                S=g@cov@g.T
                assert np.linalg.eigvalsh(S).min()>0
                half=3*np.sqrt(np.diag(S))
                inputs.extend([mean-half,mean+half])
    # Each coordinate support function is affine plus a norm, convex in time
    # and projection factors. Corners give the outer box for the full interval.
    offsets=np.array(inputs)
    vertices=np.array([coord(x) for x in itertools.product(*zip(offsets.min(0),offsets.max(0)))])
    lo,hi=vertices.min(0),vertices.max(0)
    assert np.array_equal(np.rint(lo),np.rint(hi))
    return lo,hi,dict(model='DR2_POSITION_HSOY_PM_PARALLAX_0_TO_100_MAS_STRESS' if missing else 'DR2_5_PARAM',
                     covariance=cov.tolist(),lo=lo.tolist(),hi=hi.tolist())
def run():
    data=load(here/'DR2.json')['dr2single']['value']
    ref={q['source_id']:q for q in data}
    assert len(ref)==len(data)==25 and set(ref)==set(load(here/'dr2.json'))
    stars=sources()
    lib=models()
    evidence=[];summary=[]
    for sec in (20,25,17):
        geo=load(N/f'sector{sec}-geometry.json')
        group=[s for s in stars if s['sec']==sec]
        target=group[0]
        depth=target['star']['depth']
        rows=[]
        for i,s in enumerate(group):
            assert s['star']['ordinal']==i and s['error']>0 and s['star']['depth']==depth
            f=10**((target['tmag']-s['tmag'])/2.5)
            assert abs(f/s['star']['ratio']-1)<1e-8
            lo,hi,ast=envelope(ref[s['gaia']],s,geo)
            rows.append(dict(sec=sec,i=i,id=s['gaia'],tmag=s['tmag'],error=s['error'],astrometry=ast,
                             fmin=f*10**(-1.2*s['error']),fmax=f*10**(1.2*s['error']),prf=[]))
            for offset in (0,44):
                # Include every detector interpolation knot in the uncertainty rectangle.
                x=[lo[0],hi[0]]+[c-offset for c in (45,557,1069,1580,2092) if lo[0]<c-offset<hi[0]]
                y=[lo[1],hi[1]]+[r for r in (1,513,1025,1536,2048) if lo[1]<r<hi[1]]
                samples=np.array([apertures(lib,geo,xy,offset) for xy in itertools.product(x,y)])
                low=float(samples[:,2].min())
                high=float(samples[:,3].max())
                assert 0<=low<=high<=1
                rows[-1]['prf'].append(dict(offset=offset,lower=low*rows[-1]['fmin'],upper=high*rows[-1]['fmax'],
                    outside=bool(samples[:,4].max())))
        for j,offset in enumerate((0,44)):
            low=np.array([s['prf'][j]['lower'] for s in rows])
            high=np.array([s['prf'][j]['upper'] for s in rows])
            tail=np.array([(s['fmax']-v) if s['prf'][j]['outside'] else 0 for s,v in zip(rows,high)])
            assert low[0]>0 and (high>=low).all() and (tail>=0).all()
            def bound(index):
                u=math.fsum(high[index])
                l=math.fsum(np.delete(low,index))
                w=math.fsum(tail[index])
                ratio=u/(u+l)/depth
                # A common lower fraction c retained in each 13x13 stamp.
                # With outside aperture pixels the remaining mass could fall inside them.
                c=(1-depth)*(u+w)/(depth*l+(1-depth)*w)
                if c<1:
                    b=u+(1-c)*w
                    assert math.isclose(b/(b+c*l),depth,rel_tol=1e-11)
                return dict(depth_ratio=ratio,stamp_capture_strictly_over=c if c<1 else None)
            for i,s in enumerate(rows[1:],1):s['prf'][j].update(bound([i]))
            joint=bound(list(range(1,len(rows))))
            assert all(s['prf'][j]['depth_ratio']<=joint['depth_ratio']+1e-12 for s in rows[1:])
            summary.append(dict(sec=sec,offset=offset,depth=depth,max_single=max(s['prf'][j]['depth_ratio'] for s in rows[1:]),
                       beyond=sum(int(s['prf'][j]['outside']) for s in rows[1:]),**joint))
        evidence.extend(rows)
    assert len(evidence)==25 and sum(q['astrometry']['model']=='DR2_5_PARAM' for q in evidence)==24
    return dict(scope='Conditional 3-sigma parameter and magnitude stress, observer factors +/-1.1 au, archived PRF envelopes',
        summary=summary,rows=evidence,truth_adjudicated=0,physical_exclusions=0,unresolved=22,nfpp=None)
if __name__=='__main__':print(json.dumps(run(),allow_nan=False,separators=(',',':')))
