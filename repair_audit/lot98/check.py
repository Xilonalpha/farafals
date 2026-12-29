from pathlib import Path
root=Path(__file__).resolve().parents[2]/'app/src/main'
def read(n):return next(root.rglob(n+'.kt')).read_text()
vm=read('XilonViewModel')
pdf=read('RealVettingPdfExporter')
v=read('RealVettingEngine')
for job in ('analysis','fits','sky','vetting','chat'):
 section=vm.split(job+'Job = viewModelScope.launch {')[1].split('finally')[0]
 assert 'if (!isActive) return@launch' in section
 assert job+'Job?.cancel()' in vm
assert 'current.result === result' in vm
assert 'vetting = reportSnapshot' in vm and 'fitsBls = fitsSnapshot' in vm
assert 'vettingTic(fitsBls.ticId) == cleanTic' in pdf
assert 'vettingTic(vetting.ticId) == cleanTic' in pdf
assert 'vetting.usedRawFitsData == (fitsBls != null)' in pdf
assert 'if (fitsBls == null) detection.lightCurveSample else if (fitsBls.hasUsableTransit) fitsBls.phaseFoldedPoints else emptyList()' in pdf
assert 'detection.derivedPlanetRadiusEarth' not in pdf
assert 'vettingTic(rawFitsBls.ticId) == cleanTic' in v
assert 'rawFitsBls == null && detection.secondaryEclipseTested' in v
assert 'oddDepth == null || evenDepth == null' in v
print('PASS: static source checks only, 5 jobs and 10 consistency checks')
