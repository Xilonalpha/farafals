import csv,math,numpy as np,batman
from pathlib import Path
p=Path(__file__).parent
rows=list(csv.DictReader((p/'physical.tsv').open(),delimiter='\t'));groups={}
for r in rows:groups.setdefault((float(r['period']),float(r['durationDays']),float(r['depth'])),[]).append(r)
print('period\tdurationDays\tdepth\trows\tmax_profile_delta\tmax_flux_ppm_delta')
for (P,D,depth),rs in groups.items():
 t=np.array([float(r['phase']) for r in rs]); k=np.sqrt(depth)
 par=batman.TransitParams();par.t0=0.;par.per=P;par.rp=k;par.a=(1+k)/np.sin(np.pi*D/P)
 par.inc=90.;par.ecc=0.;par.w=90.;par.u=[];par.limb_dark='uniform'
 m=batman.TransitModel(par,t,supersample_factor=11,exp_time=120/86400)
 ref=(1-m.light_curve(par))/depth;actual=np.array([float(r['profile']) for r in rs])
 delta=np.max(abs(ref-actual));print(P,D,depth,len(rs),delta,delta*depth*1e6,sep='\t')
 print("STRICT_1e-5_PPM",bool(delta*depth*1e6 < 1e-5),"worst_time",t[np.argmax(abs(ref-actual))],file=__import__("sys").stderr)
