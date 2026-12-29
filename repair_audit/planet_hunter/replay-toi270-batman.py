#!/usr/bin/env python3
"""Independent external transit kernel, same epochs, criteria, and real TESS FITS."""
import argparse
import importlib.metadata
import json
import sys
from pathlib import Path

import batman
import numpy as np
from kepler47_import import load

baseline=load('replay-toi270-frozen-shapes')


def single(t, o, shift, n):
    epoch,p,r,k,c=o
    params=batman.TransitParams()
    params.t0=epoch+shift
    params.per=p
    params.rp=r
    params.a=(1+r)/k
    params.inc=np.rad2deg(np.arccos(c))
    params.ecc=0.
    params.w=90.
    params.u=[.3,.2]
    params.limb_dark='quadratic'
    return 1-batman.TransitModel(params,t,supersample_factor=n,exp_time=baseline.EXP).light_curve(params)


def b_components(t, orbits, shifts, n):
    # Reject possible actual intersection of the opaque planet disks on the
    # stellar face, throughout the sampled exposures. Bound motion inside
    # each interval between points by (2*pi*a/P)*half the interval.
    phase_t=t[:,None]+np.linspace(-baseline.EXP/2,baseline.EXP/2,n)
    coords=[]
    for o,s in zip(orbits,shifts):
        epoch,p,r,k,c=o
        a=(1+r)/k
        phase=2*np.pi*baseline.wrapped(phase_t,epoch+s,p)/p
        x=a*np.sin(phase)
        y=a*c*np.cos(phase)
        margin=(2*np.pi*a/p)*baseline.EXP/(2*(n-1))
        coords.append((x,y,(np.cos(phase)>0)&(np.hypot(x,y) <= 1+r+margin),r,margin))
    for k,(x,y,on,r,dm) in enumerate(coords):
        for xx,yy,onn,rr,dmm in coords[k+1:]:
            if np.any(on&onn&(np.hypot(x-xx,y-yy) <= r+rr+dm+dmm)):
                raise ValueError('possible mutual disk overlap; additive batman reference is inapplicable')
    return np.array([single(t,o,s,n) for o,s in zip(orbits,shifts)])


def b_pair(t, i, shift, n):
    ds=b_components(t,baseline.ORBITS,[shift if j==i else 0. for j in range(3)],n)
    return np.delete(ds,i,axis=0).sum(axis=0),ds.sum(axis=0)


def summary(rows):
    if not rows:
        raise ValueError('missing frozen event coverage')
    q=np.array(rows)
    return dict(events=len(q),cadences=int(q[:,4].sum()),concurrent=int(q[:,5].sum()),
                improved=int((q[:,1]>0).sum()),delta_wss=float(q[:,1].sum()),
                conditional_scale=float(q[:,2].sum()/q[:,3].sum()))


def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('data',type=Path)
    p=parser.parse_args()
    version=importlib.metadata.version('batman-package')
    if version != '2.5.3':
        raise ValueError(f'expected batman-package 2.5.3, got {version}')
    # Analytical check of exposure/contact dip, and explicit refusal of
    # coincident same-track finite disks. These are geometry controls only.
    proto=baseline.ORBITS[0]
    t=np.array([proto[0],proto[0]+.5*proto[1]])
    curve=single(t,proto,0.,65)
    assert 0<curve[0]<2*proto[2]**2 and abs(curve[1])<1e-14
    try:
        b_components(t,[proto,proto],[0.,0.],65)
    except ValueError as ex:
        assert 'overlap' in str(ex)
    else:
        raise AssertionError('mutually overlapping opaque disks were double counted')
    products={}
    for s,(name,sha) in baseline.PRODUCTS.items():
        t,f,e=baseline.load(p.data,s,name,sha)
        print(f'sector {s}: verified {len(t)} native FITS rows',flush=True,file=sys.stderr)
        rows=[]
        for i in range(len(baseline.ORBITS)):
            for shift in baseline.SHIFTS:
                base=summary(baseline.assess(t,f,e,i,shift))
                checked=0.
                def check_kernel(tm,j,s):
                    nonlocal checked
                    a,b=b_pair(tm,j,s,33)
                    c,d=b_pair(tm,j,s,129)
                    checked=max(checked,float(np.abs(a-c).max()),float(np.abs(b-d).max()))
                    return c,d
                ext=summary(baseline.assess(t,f,e,i,shift,check_kernel))
                if (ext['events'],ext['cadences']) != (base['events'],base['cadences']):
                    raise ValueError('frozen event coverage diverged')
                rows.append(dict(planet='bcd'[i],shift_days=shift,existing_union=base,
                                 external_batman=ext,max_exposure_resolution_change_ppm=checked*1e6))
        products[s]=dict(product=name,sha256=sha,accepted_native=len(t),comparisons=rows)
    print(json.dumps(dict(batman_package=version,target='TOI-270',products=products),indent=2,allow_nan=False))


if __name__=='__main__':
    main()
