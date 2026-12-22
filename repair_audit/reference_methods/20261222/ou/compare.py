"""Numerical cross-check of the existing frozen OU fit, not a new observing study."""
import csv
from pathlib import Path
import celerite2
import numpy as np
from celerite2 import GaussianProcess, terms

here = Path(__file__).parent
assert celerite2.__version__ == "0.3.2" and np.__version__ == "2.3.5"
models = {"W": (0., .02), "OU400": (.0004, .02), "OU1000": (.001, .08)}
exposure = 120 / 86400
def trapezoid(t, p, t0, d):
    off = (t - t0)
    cent = off - np.rint(off / p)*p
    h, g = d / 2., .15*d
    def area(x):
        up = np.clip(x+h, 0, g)
        mid = np.clip(x+h-g, 0, d-2*g)
        down = np.clip(x-h+g, 0, g)
        return up*up/(2*g) + mid + down*(1-down/(2*g))
    return (area(cent+exposure/2) - area(cent-exposure/2)) / exposure
with (here / 'frozen.tsv').open() as stream:
    frozen = {r['name']: r for r in csv.DictReader(stream, delimiter='\t')}
with (here/'kotlin.tsv').open() as stream:
    exact = list(csv.DictReader(stream, delimiter='\t'))
cache={}
print("case\tside\tmodel\tphase\tn\tconditionalDepthPpm\tconditionalErrorPpm\tdepthDiffPpm\terrorDiffPpm")
for r in exact:
    case,side,model = (r[k] for k in ('case','side','model'))
    phase = float(r['phase'])
    cfg = frozen[case]
    p,e,d = (float(cfg[k]) for k in ('P', 'epoch', 'hours'))
    d /= 24
    key=case,side,model
    if key not in cache:
        t,y,sd=np.loadtxt(here/'cadences'/f'{case}-{side}.tsv', unpack=True)
        a,tau=models[model]
        if a:
            gp = GaussianProcess(terms.RealTerm(a=a*a, c=1/tau))
            gp.compute(t-t[0], yerr=sd)
            solve = gp.apply_inverse
        else:
            def solve(x,sd=sd): return x / sd[:,None]**2
        cache[key] = t,y,solve
    t,y,solve = cache[key]
    assert len(t)==int(r['nCadences'])
    D=np.column_stack([np.ones(len(t)),t-t[0],-trapezoid(t,p,e+p/2 if phase==0 else e,d),-trapezoid(t,p,e+p*phase,d)])
    W=solve(np.column_stack([D,y-1]))
    normal=D.T@W[:,:4]
    beta=np.linalg.solve(normal,D.T@W[:,4])
    conditional=np.sqrt(np.linalg.inv(normal)[-1,-1])*1e6
    depth=beta[-1]*1e6
    diff = depth - float(r['depthPpm'])
    err = conditional - float(r['conditionalErrorPpm'])
    assert abs(diff) < 1e-4 and abs(err) < 1e-6, r
    print(case,side,model,phase,len(t),depth,conditional,diff,err,sep='\t')
assert len(exact)==168
