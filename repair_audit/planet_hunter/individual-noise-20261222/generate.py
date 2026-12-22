import numpy as np
from pathlib import Path
import sys
out=Path(sys.argv[1]);out.mkdir(parents=True,exist_ok=True)
rng=np.random.default_rng(20261222)
for j,(n,amp,tau,jitter) in enumerate([(200,.0008,.035,.00012),(85,0,.01,.00035),(400,.002,.2,0)]):
 t=np.cumsum(rng.uniform(.0005,.008,n));e=rng.uniform(.00008,.00024,n)
 x=np.empty(n);x[0]=rng.normal()*amp
 for i in range(1,n):
  a=np.exp(-(t[i]-t[i-1])/tau);x[i]=a*x[i-1]+amp*np.sqrt(1-a*a)*rng.normal()
 y=1+.0002*t+x+rng.normal(size=n)*np.sqrt(e**2+jitter**2)
 np.savetxt(out/f'synthetic-{j}.tsv',np.c_[t+1800,y,e],delimiter='\t',fmt='%.17g')
