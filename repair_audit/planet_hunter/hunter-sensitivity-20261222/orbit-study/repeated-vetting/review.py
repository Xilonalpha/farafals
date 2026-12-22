from pathlib import Path
import hashlib,csv,subprocess,sys,ast,types,warnings,json,os
import numpy as np
from astropy.io import fits
from astropy.timeseries import BoxLeastSquares
D=Path(os.environ['BATCH_ROOT']).resolve()
R=Path(os.environ['SINTESYS_REPO_ROOT']).resolve()
S=R/'repair_audit/planet_hunter/priority-hunter-20261222/sweet'
def subset(path,names,namespace):
 mod=ast.parse(path.read_text())
 exec(compile(ast.Module(body=[node for node in mod.body if getattr(node,'name',None) in names],type_ignores=[]),str(path),'exec'),namespace)
ns=dict(np=np,sys=sys,warnings=warnings)
subset(S/'upstream-utils.py',{'sine','estimate_scatter','mark_transit_cadences','sigmaClip','WqedLSF'},ns)
exo=dict(np=np,utils=types.SimpleNamespace(**ns))
subset(S/'upstream-sweet.py',{'sweet'},exo)
targets=[('096','238870367','STANDARD'),('108','294092966','STANDARD'),('168','290032774','SHORT')]
out=[]
for batch,tic,band in targets:
 b=D/batch
 product=next(r for r in csv.DictReader((b/'products.tsv').open(),delimiter='\t') if r['tic']==tic)
 frozen=next(r for r in csv.DictReader((b/'results.tsv').open(),delimiter='\t') if r['tic']==tic and r['variant']=='ORIGINAL' and r['band']==band)
 p=float(frozen['period']);e=float(frozen['epoch']);dur=float(frozen['durationHours'])/24
 for side in 'AB':
  path=b/product['file'+side];assert hashlib.sha256(path.read_bytes()).hexdigest()==product['sha'+side] and path.stat().st_size==int(product['bytes'+side])
  with fits.open(path,memmap=True) as hd:
   assert int(hd[0].header['TICID'])==int(tic) and int(hd[0].header['SECTOR'])==int(product['sector'+side])
   h=hd[1].header;assert h['TIMESYS']=='TDB' and h['BJDREFI']==2457000 and h.get('BJDREFF',0)==0
   z=hd[1].data;t=np.array(z['TIME'],float);f=np.array(z['PDCSAP_FLUX'],float);err=np.array(z['PDCSAP_FLUX_ERR'],float);quality=np.array(z['QUALITY'],int)
  keep=np.isfinite(t)&np.isfinite(f)&np.isfinite(err)&(err>0)&(quality==0)
  rawRows=len(t);t=t[keep];f=f[keep];err=err[keep];assert np.all(np.diff(t)>0)
  med=np.median(f);assert med>0
  original=exo['sweet'](t,f/med-1,p,e,dur)*np.array([1e6,1e6,1])
  serial=''.join(f'{x:.17g}\t{y:.17g}\n' for x,y in zip(t,f))
  command=['java','-cp',os.environ['SWEET_CP'],'com.synthesis.engine.xilon.SweetReplayKt',str(p),str(e),str(dur)]
  actual=np.array([[float(v) for v in x.split('\t')] for x in subprocess.run(command,input=serial,text=True,capture_output=True,check=True).stdout.splitlines()])
  assert np.max(abs(actual[:,2:]-original[:,:2]))<1e-6
  st=BoxLeastSquares(t,f/med,dy=err/med).compute_stats(p,dur,e)
  expected=np.array([len(t),sum(st['per_transit_count']),st['depth'][0]*1e6,st['depth'][1]*1e6,st['harmonic_amplitude']*1e6,st['harmonic_delta_log_likelihood']],float)
  serial=''.join(f'{x:.17g}\t{y:.17g}\t{z:.17g}\n' for x,y,z in zip(t,f,err))
  command=['java','-cp',os.environ['HARMONIC_CP'],'com.synthesis.engine.xilon.HarmonicReplayKt',str(p),str(e),str(dur)]
  hactual=np.array(list(map(float,subprocess.run(command,input=serial,text=True,capture_output=True,check=True).stdout.strip().split('\t'))))
  assert tuple(hactual[:2])==tuple(expected[:2]) and np.max(abs(hactual[2:5]-expected[2:5]))<1e-6 and abs(hactual[5]-expected[5])<max(1e-5,abs(expected[5])*1e-11)
  bdepth=float(st['depth'][0]);result=dict(tic=tic,side=side,frozen=frozen,product=product,rawRows=rawRows,qualityRows=len(t),
    sweetOriginal=original.tolist(),sweetKotlin=actual.tolist(),sweetMaxAbsPpmDifference=float(np.max(abs(actual[:,2:]-original[:,:2]))),
    harmonicOriginal=expected.tolist(),harmonicKotlin=hactual.tolist(),harmonicAbsoluteError=abs(hactual-expected).tolist(),
    oddDepthPpm=float(st['depth_odd'][0]*1e6),oddNominalErrorPpm=float(st['depth_odd'][1]*1e6),
    evenDepthPpm=float(st['depth_even'][0]*1e6),evenNominalErrorPpm=float(st['depth_even'][1]*1e6),
    phaseHalfContrastPpm=float(st['depth_phased'][0]*1e6),phaseHalfNominalErrorPpm=float(st['depth_phased'][1]*1e6),
    secondaryAsFractionOfPrimary=float(st['depth_phased'][0]/bdepth),nominalRadiusRatioUniformUndilutedCentralBox=float(np.sqrt(bdepth)) if bdepth>0 else None)
  out.append(result)
  print(tic,side,len(t),'SWEET',original.tolist(),'harmonic',hactual.tolist(),'odd-even',result['oddDepthPpm'],result['evenDepthPpm'],'secondary',result['phaseHalfContrastPpm'],flush=True)
Path(__file__).with_name('result.json').write_text(json.dumps(out,indent=2)+'\n')
