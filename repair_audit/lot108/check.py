from blind import *
import re
def metric(t,y,r):
 phase=(t-r['epoch'])/r['trial_days']
 m=abs(phase-np.floor(phase+.5))<r['half']
 box=1-np.var(y+m*r['depth'])/np.var(y)
 scores=[]
 for k in (1,2):
  w=phase*2*np.pi*k
  x=np.column_stack((np.ones(len(t)),np.sin(w),np.cos(w)))
  scores.append(1-np.var(y-x@np.linalg.lstsq(x,y,rcond=None)[0])/np.var(y))
 return box,max(scores)
records=json.loads((base/'blind.json').read_text())
assert len(records)==16 and sum(r['passes'] for r in records)==4
assert len(list(base.glob('*.fits')))==35
assert all(json.loads((base/(s+'.json')).read_text())['data']==[] for s in ['toi','ps'])
for r in records:
 if not r['passes']:continue
 tic=r['tic']
 path=next(base.glob(f'*-s0003-*{tic}-*.fits'))
 t,y,e=read(path,tic,3)
 box,wave=metric(t,y,r)
 counts=[]
 for path in sorted(base.glob(f'*-*{tic}-*.fits')):
  sector=int(path.name.split('-')[1][1:])
  if sector==3:continue
  t,y,e=read(path,tic,sector)
  counts.append(evaluate(t,y,e,r['trial_days'],r['epoch'],r['half'],r['depth']))
 covered,hits=map(sum,zip(*counts))
 print(tic,round(float(box),4),round(float(wave),4),len(counts),int(covered),int(hits))
 if tic==167549764:
  assert wave>.35 and wave>box+.1 and hits<covered
 else:assert hits==0
src=base.parents[1]/'app/src/main'
def source(n):return next(src.rglob(n+'.kt')).read_text()
assert 'estimateSapDilutionDepth(measuredDepth' in source('RealVettingEngine')
assert 'rawFitsBls?.headerTicIdVerified == true' in source('RealVettingEngine')
assert 'fluxColumn != "SAP_FLUX"' in source('SapDilutionPolicy')
assert 'unmatchedConfirmedHost || unmatchedToi' in source('XilonRepository')
assert 'rawFitsBls?.shape?.needsReview' in source('RealVettingEngine')
curated=re.findall(r'TargetStarCandidate\(\s+ticId = "(\d+)".*?raDeg = ([-.\d]+),\s+decDeg = ([-.\d]+)',source('XilonRepository'),re.S)
assert len(curated)==6
for tic,x,y in curated:
 assert re.search(r'LocalTicCoordinateEntry\("'+tic+'", "[^"]+", '+re.escape(x)+', '+re.escape(y)+',',source('AstrometryEngine'))
