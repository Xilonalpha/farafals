"""Exact public numerical extractor plus unchanged production deps.
Only receiver class type references are renamed from the Android class to
the inherited standalone Engine wrapper. No mathematical body edited.
"""
import pathlib,hashlib,runpy,sys
ROOT=pathlib.Path.cwd()
W=pathlib.Path(sys.argv[1]);W.mkdir(exist_ok=False)
expected={}
for line in pathlib.Path(__file__).with_name('PUBLIC-SOURCE-SHA256.txt').read_text().splitlines():
 h,p=line.split('  ',1);expected[p]=h
for p,h in expected.items():assert hashlib.sha256((ROOT/p).read_bytes()).hexdigest()==h
source=runpy.run_path(str(ROOT/'repair_audit/planet_hunter/replay-unpromoted.py'))['source']()
assert 'requireFitsHeap(' in source and 'internal fun scanBoxLeastSquares(' in source
assert 'internal fun predictSector(' in source and 'HunterBlsResolution.STANDARD' in source
(W/'Engine.kt').write_text(source)
engine=ROOT/'app/src/main/java/com/synthesis/engine/xilon'
for n in ('HunterResiduals','HunterTceMatch','PlanetHunterPolicy','TransitShape','HunterErrorSelection','HunterMaskedHoldout','HunterCoherentShadow','HunterThirdAlias','HunterHeldoutStack','HunterJointTransitDiagnostic','HunterCorrelatedTransitDiagnostic','HunterNoiseEstimator'):
 p=engine/(n+'.kt')
 raw=p.read_text()
 # Exact receiver adaptation already used by prior standalone evidence.
 transformed=raw.replace('TessFitsLightCurveEngine.','Engine.')
 (W/(n+'.kt')).write_text(transformed)
