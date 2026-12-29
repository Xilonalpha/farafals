import csv, collections, math
import numpy as np
import batman
from pytransit import QuadraticModel
from pathlib import Path
import importlib.metadata as md
print("versions",md.version("batman-package"),md.version("pytransit"))
groups=collections.defaultdict(list)
for row in csv.DictReader(open("quadratic-replay.tsv"),delimiter="\t"):
    row={k:float(v) for k,v in row.items()}
    keys=tuple(row[k] for k in ("period","duration","radius","impact","u1","u2","exposure","semi_major","inc_deg"))
    groups[keys].append(row)
out=[]
for (p,d,k,b,u1,u2,e,a,inc),rows in groups.items():
    t=np.array([r["time"] for r in rows])
    f=np.array([r["flux"] for r in rows])
    par=batman.TransitParams()
    par.t0=0.;par.per=p;par.rp=k;par.a=a;par.inc=inc;par.ecc=0.;par.w=90.;par.u=[u1,u2];par.limb_dark="quadratic"
    model=batman.TransitModel(par,t,supersample_factor=11,exp_time=e)
    bf=model.light_curve(par)
    pt=QuadraticModel(interpolate=False)
    # Match the 11 equally spaced endpoints of batman and Kotlin. PyTransit
    # native subsampling convention may differ.
    subt=(t[:,None]+np.linspace(-e/2,e/2,11)[None,:]).ravel()
    pt.set_data(subt)
    pf=pt.evaluate(k,[u1,u2],0.,p,a,np.deg2rad(inc)).reshape(-1,11).mean(axis=1)
    # Keep errors of the independent reference methods as well.
    out.append((p,d,k,b,u1,u2,e,a,inc,len(t),np.max(abs(f-bf))*1e6,np.max(abs(f-pf))*1e6,np.max(abs(bf-pf))*1e6))
with open("quadratic-comparison.tsv","w") as stream:
    writer=csv.writer(stream,delimiter="\t")
    writer.writerow("period duration radius impact u1 u2 exposure semi_major inc_deg count batman_ppm pytransit_ppm upstream_delta_ppm".split())
    writer.writerows(out)
print("rows",sum(x[9] for x in out),"groups",len(out),"max ppm",np.max(np.array(out)[:,-3:],axis=0))
