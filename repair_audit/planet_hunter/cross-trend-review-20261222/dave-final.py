from pathlib import Path
import csv, subprocess, concurrent.futures, numpy as np
p=Path(__file__).parent
run=p/'dave'/'run';run.mkdir(exist_ok=True)
binary=p/'dave'/'modshift'
def prep(r,i):
 name=f"{r['tic']}-{r['band']}-{i}"
 y=np.loadtxt(p/'final-new-output'/f"{r['tic']}-{i}.tsv")
 n=len(y);period,epoch,hours,depth=(float(r[k]) for k in ('P','T0','Dhours','depthPpm'))
 center=y[:,0]-epoch; center-=np.rint(center/period)*period
 d=hours/24;h,g=d/2,.15*d
 def area(x):
  up=np.clip(x+h,0,g);mid=np.clip(x+h-g,0,d-2*g);down=np.clip(x-h+g,0,g);return up*up/(2*g)+mid+down*(1-down/(2*g))
 e=120/86400
 template=(area(center+e/2)-area(center-e/2))/e
 path=run/(name+'.tsv')
 np.savetxt(path,np.column_stack([y[:,0],y[:,1],-depth*1e-6*template]),fmt='%.17g')
 return (name,n,path.name,period,epoch)
def execute(arg):
 name,n,filename,period,epoch=arg
 try:
  r=subprocess.run([binary,filename,name,name,str(period),str(epoch),'0'],cwd=run,text=True,stdout=subprocess.PIPE,stderr=subprocess.PIPE,timeout=60)
  return name,n,r.returncode,r.stdout.strip()
 except subprocess.TimeoutExpired:return name,n,'TIMEOUT',''
jobs=[prep(r,i) for r in csv.DictReader((p/'final-new-replay.tsv').open(),delimiter='\t') if r['Aqualified']=='true' for i in (0,1) if (p/'final-new-output'/f"{r['tic']}-{i}.tsv").exists()]
print('case_side\tn\texit\tupstream_output')
with concurrent.futures.ThreadPoolExecutor(max_workers=2) as pool:
 for row in pool.map(execute,jobs): print(*row,sep='\t',flush=True)
