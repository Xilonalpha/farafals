from blind import *
import sys
sys.path.insert(0,str(base.parent/'lot107'))
import pixels,hashlib
for row in json.loads((base/'blind.json').read_text()):
 if not row['passes']:continue
 tic=row['tic'];p=row['trial_days'];epoch=row['epoch'];half=row['half'];depth=row['depth']
 for path in sorted(base.glob('*'+str(tic)+'*.fits')):
  sector=int(path.name.split('-')[1][1:])
  if sector==3:continue
  t,y,e=read(path,tic,sector)
  print(tic,sector,evaluate(t,y,e,p,epoch,half,depth),evaluate(t,y,e,p,epoch+p/4,half,depth))
 if '--download' in sys.argv:
  import subprocess
  meta=json.loads((base/f'{tic}.json').read_text())
  target=base/f'{tic}.tp'
  subprocess.run(['curl','-fsSL','-m','100',meta['url'],'-o',str(target)],check=True)
  blob=target.read_bytes()
  assert hashlib.sha256(blob).hexdigest()==meta['sha256']
  for label,shift in [('transit',0),('control',.25)]:
   x,y,a=pixels.maps(blob,str(tic),p,epoch,half,shift)
   assert np.allclose(a,np.array(meta[label]).reshape(-1,121))
 if '--extract' in sys.argv:
  b=Path(f'/tmp/{tic}.tp').read_bytes()
  d=dict(url='https://mast.stsci.edu/api/v0.1/Download/file?uri=mast%3ATESS%2Fproduct%2Ftess2018263035959-s0003-'+str(tic).zfill(16)+'-0123-s_tp.fits',sha256=hashlib.sha256(b).hexdigest(),ephemeris=[p,epoch,half])
  for label,shift in [('transit',0),('control',.25)]:
   x,y,a=pixels.maps(b,str(tic),p,epoch,half,shift)
   d.update(x=x,y=y);d[label]=a.tolist()
  (base/f'{tic}.json').write_text(json.dumps(d))
 d=json.loads((base/f'{tic}.json').read_text())
 for label in ('transit','control'):
  a=np.array(d[label]).reshape(-1,121)
  print(tic,label,pixels.classify(a,d['x'],d['y']) if len(a)>=3 else (len(a),'insufficient'))
