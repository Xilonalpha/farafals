#!/usr/bin/env python3
"""Call the unmodified published STANLEY timing routine on frozen systems: component only."""
import argparse
import hashlib
import importlib.metadata
import importlib.util
import json
from pathlib import Path
import numpy as np
from ias15_frozen_replay import geometry, kp, sys3, toi

AU_M=149597870700.
DAY_S=86400.


def resolve():
    distribution=importlib.metadata.distribution("stanley-cbp")
    if distribution.version!="0.2.8":
        raise RuntimeError("Expected author release stanley-cbp==0.2.8")
    path=distribution.locate_file("stanley_cbp/Stanley_TransitTiming.py")
    # Load this package component directly to avoid importing unrelated HPC/de-trending
    # paths. No upstream function, source file, or runtime dependency is replaced.
    digest=hashlib.sha256(path.read_bytes()).hexdigest()
    if digest!="5298f231f5b66965098cbf68710ad9bc0e33722dd2cd9b4212fd196cd943641b":
        raise RuntimeError("The published upstream timing file has changed")
    spec=importlib.util.spec_from_file_location("Stanley_TransitTiming",path)
    mod=importlib.util.module_from_spec(spec)
    spec.loader.exec_module(mod)
    return mod.TransitTiming_nbody_lite,digest


def seconds_state(epoch,mass,r,v,G,ra,rp):
    # STANLEY's implementation tests foreground on +y, independent audit used +z.
    # Rotate x,y,z -> x,z,-y (orthogonal, proper, with unchanged sky-plane norms).
    def rotate(x):
        return np.asarray(x)[:,[0,2,1]] * [1,1,-1]
    result=sys3(epoch*DAY_S,mass,rotate(r)*AU_M,rotate(v)*AU_M/DAY_S,G*AU_M**3/DAY_S**2,1e-12)
    result.dt=.025*DAY_S
    result.particles[0].r=ra*AU_M
    result.particles[2].r=rp*AU_M
    # The upstream function explicitly uses two active masses, so testing finite
    # planet back-reaction via this function would misrepresent its computation.
    return result


def compare(run,sim,end,spacing,offset,refs,association_bound_days):
    result=run(sim,end*DAY_S,spacing,maxCompTime=90)
    pairs=[]
    centers=np.asarray(result['transitTimes'])/DAY_S+offset
    durations=np.asarray(result['transitDurations'])/3600.
    if not result['stable'] or result['exceedMaxCompTime'] or sim.t<end*DAY_S:
        raise RuntimeError("Upstream timing routine did not reach prescribed horizon")
    # Published timing stack assumes a central crossing and returns no impact
    # gate. Associate with separate exact geometric-overlap references only here.
    eligible=(sim.t / DAY_S + offset)
    for expected in refs:
        choices=np.flatnonzero(np.abs(centers-expected)<association_bound_days)
        pairs.append(dict(exact_geometric_center=expected,candidates=len(choices),
            **(dict(stanley_center=float(centers[choices[0]]),
                    approximate_duration_hours=float(durations[choices[0]]),
                    delta_minutes=float((centers[choices[0]]-expected)*1440)) if len(choices)==1 else {})))
    return dict(paired=pairs,upstream_reported_crossings=len(centers),
                upstream_crossings_after_prescribed_end=int((centers>end+offset).sum()),
                upstream_centers=list(map(float,centers)),reached_prescribed_end=eligible>=end+offset,
                stable=bool(result['stable']))


def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("frozen",type=Path)
    opt=parser.parse_args()
    prior=json.loads(opt.frozen.read_text())
    run,digest=resolve()
    summaries={}
    for name,p in kp.ORBITS.items():
        total=kp.GMA*(1+kp.Q)
        rb,vb=kp.BINARY.state(p.epoch,total)
        rt,vt=p.state(p.epoch,total)
        rr=np.vstack((-kp.Q/(1+kp.Q)*rb,rb/(1+kp.Q),rt))
        vv=np.vstack((-kp.Q/(1+kp.Q)*vb,vb/(1+kp.Q),vt))
        sim=seconds_state(p.epoch,[1.043,1.043*kp.Q,0.],rr,vv,kp.GM_SUN,kp.R_PRIMARY,kp.R_PRIMARY*kp.RATIOS[name])
        sim.integrate(kp.HOLDOUT_AFTER*DAY_S)
        refs=[x['t'] for x in prior['kepler47'][name]['predictions'] if x['overlaps']]
        summaries['Kepler-47 '+name]=compare(run,sim,kp.PREDICT_TO,29.4*60,0.,refs,.15)
    sim=seconds_state(186.,[toi.m[0],toi.m[1],0],toi.r,toi.v,toi.G,.0060,.0004)
    sim.integrate(3380.*DAY_S)
    s=compare(run,sim,4060.,120.,-2000.,prior['toi1338']['btjd'],.2)
    s['comparability']='The upstream function removes back-reaction; reference retains TOI-1338 planet mass.'
    massless=sys3(186.,[toi.m[0],toi.m[1],0],toi.r,toi.v,toi.G,1e-12)
    roots=geometry(massless,3380.,4060.,.125,.0064)
    refs=[x['t']-2000. for x in roots if x['overlaps']]
    sim=seconds_state(186.,[toi.m[0],toi.m[1],0],toi.r,toi.v,toi.G,.0060,.0004)
    sim.integrate(3380.*DAY_S)
    s['massless_ias15_geometric_control']=compare(run,sim,4060.,120.,-2000.,refs,.15)
    summaries['TOI-1338 b']=s
    print(json.dumps(dict(package='stanley-cbp==0.2.8',upstream_timing_source_sha256=digest,results=summaries),
                     indent=2,allow_nan=False))


if __name__=="__main__":
    main()
