#!/usr/bin/env python3
"""Official REBOUND IAS15 on existing frozen geometry: not STANLEY, ELC, or a detection."""
import argparse
import csv
import hashlib
import importlib.util
import json
import math
from pathlib import Path
import sys

import numpy as np
import rebound
from scipy.optimize import brentq
import toi1338_cartesian as toi

HERE=Path(__file__).resolve().parent


def module(filename):
    s=importlib.util.spec_from_file_location(filename,HERE/f"{filename}.py")
    o=importlib.util.module_from_spec(s)
    sys.modules[s.name]=o
    s.loader.exec_module(o)
    return o


kp=module("kepler47-physical-replay")
kf=module("kepler47-physical-fits-audit")


def sys3(epoch, mass, r, v, G, epsilon):
    sim=rebound.Simulation()
    sim.t=epoch
    sim.dt=.025
    sim.G=G
    sim.integrator="ias15"
    sim.ri_ias15.epsilon=epsilon
    for m,p,u in zip(mass,r,v,strict=True):
        sim.add(m=float(m),x=float(p[0]),y=float(p[1]),z=float(p[2]),vx=float(u[0]),vy=float(u[1]),vz=float(u[2]))
    if mass[-1]==0:
        sim.N_active=len(mass)-1
    return sim


def relative(sim):
    a=sim.particles[0]
    b=sim.particles[2]
    return np.array([b.x-a.x,b.y-a.y,b.z-a.z]), np.array([b.vx-a.vx,b.vy-a.vy,b.vz-a.vz])


def f_dot(sim):
    r,v=relative(sim)
    return float(r[:2]@v[:2])


def geometry(start, left, end, spacing, radius):
    sim=start.copy()
    assert start.t<=left<end
    sim.integrate(left)
    y=f_dot(sim)
    events=[]
    for t in np.r_[np.arange(left+spacing,end,spacing),end]:
        previous=sim.copy()
        sim.integrate(float(t))
        yr=f_dot(sim)
        if y<0<=yr:
            def at(x):
                s=previous.copy()
                s.integrate(x)
                return s
            root=brentq(lambda x:f_dot(at(x)),left,float(t),xtol=1e-10)
            r,_=relative(at(root))
            if r[2]>0:
                rho=float(np.linalg.norm(r[:2]))
                events.append(dict(t=root,rho=rho,overlaps=rho<radius))
        left,y=float(t),yr
    return events


def match(a,b):
    if len(a)!=len(b) or [p['overlaps'] for p in a]!=[p['overlaps'] for p in b]:
        raise ValueError(f"Convergence changed foreground root counts/classification: {len(a)}, {len(b)}")
    if len(a)==0:
        raise ValueError("Numerical comparison had no foreground roots")
    return max(abs(x['t']-y['t'])*86400 for x,y in zip(a,b,strict=True))


def analytic_control():
    radius=.1
    sim=sys3(0,[1.,0.,0.],[[0,0,0],[3,0,0],[radius,0,0]],
             [[0,0,0],[0,0,0],[0,0,math.sqrt(1/radius)]],1.,1e-12)
    # After one quarter orbit: x=0, z=r. In units G*M=1, P=2*pi*sqrt(r^3).
    t_expected = (math.pi / 2) * math.sqrt(radius**3)
    sim.integrate(t_expected)
    p,_=relative(sim)
    error=float(np.linalg.norm(p-[0,0,radius]))
    if error>1e-10:
        raise ValueError(f"IAS15 circular reference failed in AU: {error}")
    return error


def kepler47():
    reports={}
    for name,p in kp.ORBITS.items():
        total=kp.GMA*(1+kp.Q)
        rb,vb=kp.BINARY.state(p.epoch,total)
        rt,vt=p.state(p.epoch,total)
        rr=np.vstack((-kp.Q/(1+kp.Q)*rb,rb/(1+kp.Q),rt))
        vv=np.vstack((-kp.Q/(1+kp.Q)*vb,vb/(1+kp.Q),vt))
        limit=kp.R_PRIMARY*(1+kp.RATIOS[name])
        a=geometry(sys3(p.epoch,[1.043,1.043*kp.Q,0.],rr,vv,kp.GM_SUN,1e-9),
                   kp.HOLDOUT_AFTER,kp.PREDICT_TO,.125,limit)
        b=geometry(sys3(p.epoch,[1.043,1.043*kp.Q,0.],rr,vv,kp.GM_SUN,1e-12),
                   kp.HOLDOUT_AFTER,kp.PREDICT_TO,.0625,limit)
        ref=kp.predict(name,p,2e-11,kp.SCAN_SPACING/2)
        err=match(a,b); d=match(b,ref)
        if err>1 or d>15:
            raise ValueError(f"Kepler47 {name} numerical comparison failed: {err}s, {d}s")
        reports[name]=dict(max_resolution_shift_seconds=err,max_dop853_difference_seconds=d,predictions=b)
    return reports


def toi1338():
    timing=[]
    for eps,spacing in [(1e-9,.25),(1e-12,.125)]:
        events=geometry(sys3(186.,toi.m,toi.r,toi.v,toi.G,eps),3380.,4060.,spacing,.0064)
        timing.append([p for p in events if p['overlaps']])
    err=match(*timing)
    ref=[dict(t=t+2000.,overlaps=True) for t,_,_ in toi.run(3e-13,.125)]
    d=match(timing[1],ref)
    if err>1 or d>1 or len(ref)!=8:
        raise ValueError(f"TOI-1338 numerical comparison failed: {err}s, {d}s")
    return dict(max_resolution_shift_seconds=err,max_dop853_difference_seconds=d,btjd=[p['t']-2000. for p in timing[1]])


def score_kepler(report, directory):
    # Load all holdout times/flux only after all IAS15 predictions were generated.
    table=HERE/'kepler47-2019-transits.tsv'
    if hashlib.sha256(table.read_bytes()).hexdigest()!=kp.EXPECTED_TABLE:
        raise ValueError("Published transit table does not match pin")
    with table.open() as f:
        rows=list(csv.DictReader(f,delimiter='\t'))
    times={}
    for quarter,code in enumerate(kf.PINS,13):
        t,f,count,good=kf.read(directory/f'kplr010020423-{code}_llc.fits',code,quarter)
        times[quarter]=t
    for planet,entry in report.items():
        candidates=entry['predictions']
        entry['fits_good_rows_by_quarter']={q:len(t) for q,t in times.items()}
        entry['coverage_only']=[dict(predicted=x['t'],cadences_by_quarter={q:int((np.abs(t-x['t'])<=.04).sum())
                                      for q,t in times.items()}) for x in candidates if x['overlaps']]
        used=set()
        held_out=[]
        for row in rows:
            measured=float(row['measured_bjd_minus_2455000'])
            if row['planet']!=f'Kepler-47 {planet}' or not kp.HOLDOUT_AFTER<measured<=kp.PREDICT_TO:
                continue
            hits=[(i,x) for i,x in enumerate(candidates) if abs(x['t']-measured)<.02*kp.ORBITS[planet].period]
            result=dict(cycle=int(row['cycle']),observed=measured,observed_error_min=float(row['error_minutes']))
            if len(hits)==1 and hits[0][0] not in used:
                i,x=hits[0]
                used.add(i)
                result.update(predicted=x['t'],geometric_overlap=x['overlaps'],residual_minutes=(measured-x['t'])*1440)
            held_out.append(result)
        entry['held_out']=held_out


def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("kepler_fits",type=Path)
    opt=parser.parse_args()
    if (rebound.__version__,rebound.__githash__) != ("4.4.11","1509463f3e5802807e69dfd7db23ff4309c56909"):
        raise ValueError("This frozen benchmark is pinned to official REBOUND 4.4.11")
    analytic=analytic_control()
    kepler=kepler47()
    tess=toi1338()
    score_kepler(kepler,opt.kepler_fits)
    tess['s27_prospective_btjd']=tess['btjd'][-1]
    tess['s27_published_2020_forecast_btjd']=2049.6930
    tess['s27_assessed_2024_measured_btjd']=2049.9515
    tess['s27_observed_minus_forecast_hours']=(2049.9515-tess['btjd'][-1])*24
    tess['s27_measured_center_in_frozen_window']=abs(tess['s27_observed_minus_forecast_hours'])<=7.91/2
    print(json.dumps(dict(engine=f"REBOUND {rebound.__version__}",commit=rebound.__githash__,
                          analytic_position_error_au=analytic,kepler47=kepler,toi1338=tess),indent=2,allow_nan=False))


if __name__=='__main__':
    main()
