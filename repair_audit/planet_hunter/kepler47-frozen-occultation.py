#!/usr/bin/env python3
"""Exposure-integrated 2012 finite-disk model scored on later real MAST Kepler flux."""
import argparse
import json
from functools import lru_cache
from pathlib import Path
import numpy as np
from numpy.polynomial.legendre import leggauss
from kepler47_import import load

orbit = load('kepler47-physical-replay')
fits = load('kepler47-physical-fits-audit')
LD = .4151  # linear primary limb darkening, 2012 Table S6
R_B_OVER_A = .3636
B_OVER_A = .00568
INNER, SIDEBAND, WINDOW = .5, .65, 1.5  # fixed days from frozen center


@lru_cache(maxsize=None)
def nodes(n):
    return leggauss(n)


def blocked(z, p, u=LD, order=32):
    """Fraction of stellar primary's limb-darkened flux blocked by an opaque disk.

    On a stellar annulus r, masks the azimuth satisfying
    r**2 + z**2 - 2*r*z*cos(theta) <= p**2. Dimensionless in stellar radii.
    """
    if z >= 1+p:
        return 0.
    # Whole annuli covered if the occluder contains the stellar centre.
    r_full = min(1., max(0., p-z))
    weighted_area = (1-u)*r_full**2 + 2*u/3*(1-(1-r_full*r_full)**1.5)
    lo, hi = abs(z-p), min(1., z+p)
    if hi > lo and z > 0.:
        n, w = nodes(order)
        r = (hi+lo)/2 + n*(hi-lo)/2
        angle = np.arccos(np.clip((r*r+z*z-p*p)/(2*r*z),-1,1))
        intensity = 1-u+u*np.sqrt(1-r*r)
        weighted_area += (hi-lo)/np.pi * np.dot(w,angle*r*intensity)
    return float(weighted_area/(1-u/3))


def at(t, geom, p):
    r,_ = geom(float(t))
    return blocked(np.linalg.norm(r[:2])/orbit.R_PRIMARY,p)/(1+B_OVER_A) if r[2]>0 else 0.


def exposure(t, dt, geom, p, order):
    n,w=nodes(order)
    return float(np.dot(w,[at(t+x*dt/2,geom,p) for x in n])/2)


def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('frozen_report',type=Path)
    parser.add_argument('fits_directory',type=Path)
    args=parser.parse_args()
    prior=json.loads(args.frozen_report.read_text())['results']
    frames={}
    for q,code in enumerate(fits.PINS,13):
        name=f'kplr010020423-{code}_llc.fits'
        frames[q]=fits.read(args.fits_directory/name,code,q,include_error=True)
        if not .020 < frames[q][3] < .021:
            raise ValueError(f'not an expected long cadence in Q{q}')

    def eclipse_free(t, dt):
        pos,_=orbit.BINARY.state(float(t),orbit.GMA*(1+orbit.Q))
        # Conservative dilation of predicted stellar overlap by positional travel
        # at the binary relative periastron speed over half the cadence, + radius margin.
        mu = orbit.GMA*(1+orbit.Q)
        a = (mu*(orbit.BINARY.period/(2*np.pi))**2)**(1/3)
        e = np.hypot(orbit.BINARY.ecos, orbit.BINARY.esin)
        vmax = np.sqrt(mu*(1+e)/(a*(1-e)))
        return np.linalg.norm(pos[:2]) > 1.1*(1+R_B_OVER_A)*orbit.R_PRIMARY + vmax*dt/2

    events={k:[i['t'] for i in v['predictions'] if i['overlaps']] for k,v in prior.items()}
    for key, op in orbit.ORBITS.items():
        reproduced=[x['t'] for x in orbit.predict(key,op,2e-11,orbit.SCAN_SPACING/2) if x['overlaps']]
        if len(reproduced) != len(events[key]) or not np.allclose(reproduced,events[key],rtol=0,atol=1e-6):
            raise ValueError('input events differ from frozen physical model')
    out=[]
    for key, op in orbit.ORBITS.items():
        geom=orbit.integrate_geometry(op,2e-11)
        p=orbit.RATIOS[key]
        for center in events[key]:
            if center>max(t.max() for t,_,_,_ in frames.values()):
                continue
            for q,(t,f,err,dt) in frames.items():
                use=(np.abs(t-center)<=WINDOW)&(t>orbit.HOLDOUT_AFTER)
                if not np.any(use):
                    continue
                x=t[use]-center
                good=np.array([eclipse_free(a,dt) and not any(
                   abs(c-a)<=INNER+.05 for k,centers in events.items() if k!=key for c in centers) for a in t[use]])
                valid_x=x[good]; flux=f[use][good].astype(float); error=err[use][good].astype(float)
                side=np.abs(valid_x)>=SIDEBAND
                test=np.abs(valid_x)<=INNER
                row=dict(planet=key,quarter=q,center_bjd_minus_2455000=center,
                         sideband_n=int(side.sum()),central_n=int(test.sum()),
                         removed_eclipse_or_overlap_n=int((~good).sum()),cadence_days=dt, fits_sha256=fits.PINS[list(fits.PINS)[q-13]])
                out.append(row)
                if (test.sum()<8 or (valid_x[side]<0).sum()<5 or (valid_x[side]>0).sum()<5):
                    row['status']='insufficient fixed-window coverage'
                    continue
                scale=np.median(flux[side])
                w=error[side]/scale
                xreg=np.c_[np.ones(len(valid_x)),valid_x]
                coef=np.linalg.lstsq(xreg[side]/w[:,None],flux[side]/scale/w,rcond=None)[0]
                baseline=xreg[test]@coef
                null=flux[test]/scale-baseline
                here=valid_x[test]+center
                low=np.array([exposure(s,dt,geom,p,16) for s in here])
                high=np.array([exposure(s,dt,geom,p,64) for s in here])
                flux_delta=baseline*high
                phot_err=error[test]/scale
                residual=null+flux_delta
                row.update(status='scored descriptively' if high.max()>0. else 'no sampled modeled occultation',
                           template_peak_ppm=float(high.max()*1e6),
                           mid_exposure_peak_ppm=float(max(at(s,geom,p) for s in here)*1e6),
                           quadrature_max_delta_ppm=float(np.abs(low-high).max()*1e6),
                           rms_null_ppm=float(np.sqrt(np.mean(null**2))*1e6),
                           rms_model_ppm=float(np.sqrt(np.mean(residual**2))*1e6),
                           delta_chi2_descriptive=float(np.sum((null/phot_err)**2-(residual/phot_err)**2)))
    print(json.dumps(dict(test='frozen 2012 finite-disk, finite-cadence primary occultation',
                          windows_days=[INNER,SIDEBAND,WINDOW],
                          rows=out),indent=2,allow_nan=False))


if __name__=='__main__':
    main()
