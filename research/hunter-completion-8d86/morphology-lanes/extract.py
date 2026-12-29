"""Pin exact original code and bind already preserved six FITS arrays to planned contexts."""
import hashlib,json,subprocess
from pathlib import Path
H=lambda b:hashlib.sha256(b).hexdigest()
here=Path(__file__).resolve().parent;base=here.parent.parent
p=(here/'PLAN.json').read_bytes();assert H(p)=='253eebf03f14c37c9ed3e16dedd9cd3e2278a44acef1bfcf0ea3d7a6467d623a';plan=json.loads(p)
source=(base/'public-regression-toi270/nuisance/TessFitsLightCurveEngine.kt').read_bytes();assert H(source)==plan['engine_sha256'];s=source.decode()
assert subprocess.check_output(['git','hash-object',str(here/'PlanetHunterPolicy.kt')]).decode().strip()==plan['policy_git_blob']
decl=s[s.index('data class RawFitsCadence('):s.index('data class BlsPeriodogramPoint(')]
trend=s[s.index('    internal fun detrendLightCurve('):s.index('    /** A fitted box at a chosen trial frequency;')]
morph=s[s.index('    internal data class OddEvenSecondaryStats('):s.index('    internal fun buildPhaseFoldedCurve(')]
res=(here/'HunterResiduals-original.kt.txt').read_text();assert subprocess.check_output(['git','hash-object',str(here/'HunterResiduals-original.kt.txt')]).decode().strip()=='3092c48b66071a314d7f2709732da6948956d6e4'
mask=res[res.index('    fun apply(rows: List<RawFitsCadence>'):res.index('    fun usable(residual:')]
# Minimal immutable input holder for the original mask function; no new masking algorithm.
out=here/'ExactMorphology.kt';assert not out.exists();out.write_text('package com.synthesis.engine.xilon\nimport kotlin.math.*\n'+decl+trend+morph+'\ndata class HunterEphemeris(val tic:Long,val periodDays:Double,val epochBtjd:Double,val durationHours:Double)\nobject HunterResiduals {\n'+mask+'}\n')
old=(here.parent/'mono-screen-lane/INPUTS.json').read_bytes();assert H(old)=='05612f06d8b19700dd7abcc5640b2d8da4fdbcb8f91f9f46ad0bba7cd4786c74'
mono=json.loads(old)
for q in plan['inputs']:
 for lane,r in q['products'].items():
  x=next(k for k in mono['inputs'] if k['digest']==r['digest']);assert x['tic']==q['tic'] and x['sector']==r['sector'] and x['rawCadences']==r['rawRows']
  raw=(here.parent/'mono-screen-lane'/x['filename']).read_bytes();assert H(raw)==x['input_sha256'];r.update(input_filename=x['filename'],input_sha256=H(raw))
plan.update(plan_sha256=H(p),extracted_source_sha256=H(out.read_bytes()),prior_mono_input_manifest_sha256=H(old))
out=here/'INPUTS.json';assert not out.exists();out.write_text(json.dumps(plan,sort_keys=True,indent=2,allow_nan=False)+'\n');print(H(out.read_bytes()))
