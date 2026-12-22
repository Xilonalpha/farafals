from pathlib import Path
import numpy as np,csv,time,hashlib,gerbls,math
assert gerbls.__version__=='0.8.1'
bounds={r[0]:r[1:] for r in csv.reader(open('bounds.tsv'),delimiter='\t')}
panel=list(csv.DictReader(open('panel.tsv'),delimiter='\t'))
with open('nominees-no-downsample.tsv','w',buffering=1) as out:
 w=csv.writer(out,delimiter='\t',lineterminator='\n');w.writerow(['tic','period','epoch','duration_days','depth','delta_chi2','grid','min_grid','max_grid','sha_grid','elapsed_sec','native_rows','baseline','flux_depth'])
 for r in panel:
  tic=r['tic']; t,y,e=np.loadtxt('cadences/'+tic+'.A.tsv').T
  n,nb,pmin,pmax=bounds[tic]
  assert len(t)==int(n) and np.all(np.isfinite(t)) and np.all(np.isfinite(y)) and np.all(np.isfinite(e)&(e>0))
  phot=gerbls.pyDataContainer();phot.store(t,y+1,e,convert_to_flux=False)
  bls=gerbls.pyFastBLS();s=time.monotonic()
  bls.setup(phot,float(pmin),float(pmax),t_samp=0.,duration_mode='constant',durations=np.array([20,40,80,160,320])/1440,downsample=False)
  bls.run(verbose=False);a=gerbls.pyBLSAnalyzer(bls)
  m=a.generate_models(1)[0];elapsed=time.monotonic()-s
  period=float(m.P);phase=float(m.t0);epoch=phase+math.ceil((float(t[0])-phase)/period)*period
  grid=np.asarray(a.P,dtype='<f8')
  w.writerow([tic,period,epoch,m.dur,m.dmag/m.mag0,m.dchi2,len(grid),float(grid.min()),float(grid.max()),hashlib.sha256(grid.tobytes()).hexdigest(),elapsed,len(t),m.mag0,m.dmag])
