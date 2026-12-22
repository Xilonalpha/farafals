"""Adapter for unchanged DAVE vetting/modshift.cpp; no production scoring."""
from pathlib import Path
import csv, subprocess, concurrent.futures
import numpy as np
p=Path(__file__).resolve().parent
r=p/'run'
r.mkdir(exist_ok=True)
def prepare(case,side):
    name=case['name']+'-'+side
    y=np.loadtxt(p.parent/'hunter-ou-reference'/'cadences'/(name+'.tsv'))
    n=len(y)
    assert 20<n<100_000 and np.isfinite(y).all() and (np.diff(y[:,0])>0).all()
    phase_period,epoch,hours,depth=(float(case[k]) for k in ('P','epoch','hours','depth'))
    dt=y[:,0]-epoch
    center=dt-np.rint(dt/phase_period)*phase_period
    d=hours/24
    h,g=d/2,.15*d
    exp=120/86400
    def area(x):
        up=np.clip(x+h,0,g)
        mid=np.clip(x+h-g,0,d-2*g)
        down=np.clip(x-h+g,0,g)
        return up*up/(2*g)+mid+down*(1-down/(2*g))
    template=(area(center+exp/2)-area(center-exp/2))/exp
    assert np.isfinite(depth) and depth>0 and (template>0).any()
    # Model-Shift expects baseline zero. Weight errors not consumed by this code.
    path=r/(name+'.tsv')
    np.savetxt(path,np.column_stack([y[:,0],y[:,1],-depth*1e-6*template]),fmt='%.17g')
    return name,n,path.name,phase_period,epoch
def run(args):
    name,n,path,period,epoch=args
    try:
        # Fixed safe ASCII basenames because the upstream tool invokes mv through the shell.
        result=subprocess.run([p/'modshift-dave',path,name,name,str(period),str(epoch),'0'],
           cwd=r,text=True,stdout=subprocess.PIPE,stderr=subprocess.PIPE,timeout=60)
    except subprocess.TimeoutExpired as e:
        return (name,n,'TIMEOUT','')
    (r/(name+'.stderr')).write_text(result.stderr)
    (r/(name+'.stdout')).write_text(result.stdout)
    return (name,n,str(result.returncode),result.stdout.strip())
with (p.parent/'hunter-ou-reference'/'frozen.tsv').open() as f:
    cases=list(csv.DictReader(f,delimiter='\t'))
work=[prepare(case,side) for case in cases for side in ('A','B')]
with concurrent.futures.ThreadPoolExecutor(max_workers=2) as pool:
    print('case_side\tn\texit\tupstream_output')
    for row in pool.map(run,work): print(*row,sep='\t',flush=True)
