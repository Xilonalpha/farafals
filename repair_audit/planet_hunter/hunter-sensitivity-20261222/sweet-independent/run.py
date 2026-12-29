import csv,hashlib,ast,types,sys,warnings,os,json,subprocess,re,concurrent.futures
from pathlib import Path
import numpy as np
from astropy.io import fits
from astropy.timeseries import BoxLeastSquares
from lmfit import minimize,Parameters
D=Path(__file__).parent
repo=Path(os.environ['SINTESYS_REPO_ROOT']).resolve()
S=repo/'repair_audit/planet_hunter/priority-hunter-20261222/sweet'
def subset(path,names,namespace):
 mod=ast.parse(path.read_text())
 exec(compile(ast.Module(body=[node for node in mod.body if getattr(node,'name',None) in names],type_ignores=[]),str(path),'exec'),namespace)
exons=dict(np=np,sys=sys,warnings=warnings)
subset(S/'upstream-utils.py',{'sine','estimate_scatter','mark_transit_cadences','sigmaClip','WqedLSF'},exons)
e=dict(np=np,utils=types.SimpleNamespace(**exons))
subset(S/'upstream-sweet.py',{'sweet'},e)
leo=dict(np=np,minimize=minimize,Parameters=Parameters)
subset(D/'leo-utils.py',{'phasefold','weighted_mean'},leo)
subset(D/'leo-models.py',{'Model','SineModel'},leo)
subset(D/'leo-fits.py',{'sweet'},leo)
def data(r,side):
 name=r['file'+side];path=D/'fits'/name
 id16=str(r['tic']).zfill(16); sect=f"s{int(r['sector'+side]):04}"
 assert name.split('-')[1]==sect and name.split('-')[2]==id16
 url='https://stpubdata.s3.amazonaws.com/tess/public/tid/'+sect+'/'+'/'.join(id16[i:i+4] for i in range(0,16,4))+'/'+name
 path.parent.mkdir(exist_ok=True)
 if not path.exists():
  temp=path.with_suffix('.part')
  subprocess.run(['curl','-fsSL','--proto','=https','--max-time','90','--retry','2',url,'-o',str(temp)],check=True);temp.replace(path)
 digest=hashlib.sha256(path.read_bytes()).hexdigest()
 expected_path=D/'expected-hashes.tsv'
 if expected_path.exists():
  expected={x['filename']:x['sha256'] for x in csv.DictReader(expected_path.open(),delimiter='\t')}
  assert digest==expected[name], f'FITS byte mismatch: {name}'
 with fits.open(path,memmap=True) as hd:
  primary=hd[0].header;h=hd[1].header
  assert int(primary['TICID'])==int(r['tic']) and int(primary['SECTOR'])==int(r['sector'+side])
  assert h['TIMESYS']=='TDB' and h['BJDREFI']==2457000 and h.get('BJDREFF',0)==0
  z=hd[1].data
  t=np.array(z['TIME'],float);f=np.array(z['PDCSAP_FLUX'],float);err=np.array(z['PDCSAP_FLUX_ERR'],float);q=np.array(z['QUALITY'],int)
 keep=np.isfinite(t)&np.isfinite(f)&np.isfinite(err)&(err>0)&(q==0)
 n=len(t);t=t[keep];f=f[keep];err=err[keep]; assert len(t)>1000 and np.all(np.diff(t)>0)
 norm=np.median(f);assert norm>0
 assert np.median(np.diff(t))*86400>115 and np.median(np.diff(t))*86400<125
 return t,f,err/norm, f/norm,dict(filename=name,sha=digest,rawRows=n,validRows=len(t),source=url)
def fitA(r):
 try:
  t,raw,err,f,rec=data(r,'A')
  model=BoxLeastSquares(t,f,dy=err)
  ds=np.array([20,40,80,160,320])/1440
  result=model.autopower(ds,minimum_period=.6,maximum_period=10,objective='likelihood',method='fast',oversample=10,frequency_factor=1)
  k=np.nanargmax(result.power)
  rec.update(period=float(result.period[k]),epoch=float(result.transit_time[k]),durationDays=float(result.duration[k]),depth=float(result.depth[k]),gridPoints=len(result.period),likelihood=float(result.power[k]))
  print('A blind',r['tic'],r['split'],rec['period'],rec['gridPoints'],flush=True)
  return dict(r,nominee=rec)
 except Exception as exc:
  print('A ERROR',r['tic'],repr(exc),flush=True);return dict(r,error=repr(exc))
def vet(r,side):
 n=r.get('nominee')
 if not n:return dict(tic=r['tic'],side=side,error='A unavailable')
 try:
  t,raw,err,f,rec=data(r,side);p=n['period'];ep=n['epoch'];dur=n['durationDays']
  assert side!='A' or rec['sha']==n['sha']
  flux=f-1
  out=e['sweet'](t,flux.copy(),p,ep,dur)*np.array([1e6,1e6,1])
  idx=exons['mark_transit_cadences'](t,p,ep,dur)
  phase=leo['phasefold'](t,p,ep);near=abs(phase)<dur/p
  zpt=leo['weighted_mean'](f[~near],err[~near])
  obj=types.SimpleNamespace(per=p,epo=ep,time=t,flux=f,flux_err=err,zpt=zpt,near_tran=near,tic=r['tic'],planetno=1,metrics={})
  leo['sweet'](obj);sig=obj.metrics['sine_sig'];amp=obj.metrics['sine_amp']
  # Actual Kotlin function receives original native raw measurements. Same number of rows as SWEET.
  kotlin=None
  if os.environ.get('KOTLIN_CP'):
   serial=''.join(f'{x:.17g}\t{y:.17g}\n' for x,y in zip(t,raw))
   cmd=['java','-cp',os.environ['KOTLIN_CP'],'com.synthesis.engine.xilon.SweetReplayKt',str(p),str(ep),str(dur)]
   k=subprocess.run(cmd,input=serial,text=True,capture_output=True,check=True)
   kotlin=np.array([[float(v) for v in x.split('\t')] for x in k.stdout.splitlines()])
   assert np.max(np.abs(kotlin[:,2:]-out[:,:2]))<1e-6
  ratio=float(max(out[:,2]));ref=float(r['reference_period'])
  print('VET',r['tic'],side,r['class'],r['split'],ratio,sig,flush=True)
  return dict(r,side=side,source=rec,period=p,epoch=ep,durationDays=dur,referenceDirectMatch=abs(p/ref-1)<.01,referenceHalfMatch=abs(2*p/ref-1)<.01,referenceDoubleMatch=abs(p/(2*ref)-1)<.01,exo=out.tolist(),exoOotRows=int(sum(~idx)),leoOotRows=int(sum(~near)),leoRatio=float(sig) if np.isfinite(sig) else None,leoAmpPpm=float(amp)*1e6 if np.isfinite(amp) else None,leoPublishedFlag=bool(sig>15 and p<10) if np.isfinite(sig) else None,kotlin=kotlin.tolist() if kotlin is not None else None)
 except Exception as exc:
  print('VET ERROR',r['tic'],side,repr(exc),flush=True);return dict(tic=r['tic'],side=side,error=repr(exc))
if __name__=='__main__':
 selection=list(csv.DictReader((D/'selection.tsv').open(),delimiter='\t'))
 assert len({r['tic'] for r in selection})==len(selection)
 # A only; avoid even a B transfer until the complete blind roster is sealed.
 stage=D/'frozen-nominees.json'
 if not stage.exists():
  with concurrent.futures.ThreadPoolExecutor(max_workers=4) as pool:
   nominees=list(pool.map(fitA,selection))
  stage.write_text(json.dumps(nominees,indent=2)+'\n')
  (D/'frozen-before-B.sha256').write_text(hashlib.sha256(stage.read_bytes()).hexdigest()+'  frozen-nominees.json\n')
 else:
  assert (D/'frozen-before-B.sha256').read_text().split()[0]==hashlib.sha256(stage.read_bytes()).hexdigest()
  nominees=json.loads(stage.read_text())
 with concurrent.futures.ThreadPoolExecutor(max_workers=4) as pool:
  result=list(pool.map(lambda p:vet(*p),[(r,s) for r in nominees for s in 'AB']))
 (D/'result.json').write_text(json.dumps(result,indent=2)+'\n')
