import hashlib,json,subprocess
from pathlib import Path
H=lambda b:hashlib.sha256(b).hexdigest()
here=Path(__file__).resolve().parent;base=here.parent.parent
p=(here/'PLAN.json').read_bytes();assert H(p)=='c79c1ead3ced4f71f96c18e0b48b724d77fc7baaeaecc3b471bebe67ad1865ea';plan=json.loads(p)
source=(base/'public-regression-toi270/nuisance/TessFitsLightCurveEngine.kt').read_bytes();assert H(source)==plan['engine_sha256'];s=source.decode()
paths={f:here/f for f in ('HunterThirdAlias.kt','TransitShape.kt')}
paths.update({'HunterResiduals.kt':here.parent/'morphology-lanes/HunterResiduals-original.kt.txt','PlanetHunterPolicy.kt':here.parent/'morphology-lanes/PlanetHunterPolicy.kt'})
for f,p in paths.items():assert subprocess.check_output(['git','hash-object',str(p)]).decode().strip()==plan['original_git_blobs'][f]
decl=s[s.index('data class RawFitsCadence('):s.index('data class BlsPeriodogramPoint(')]
sup=s[s.index('internal fun supportedEpochs('):s.index('// FITS 32-bit')]
sc=s[s.index('data class SectorCheck('):s.index('internal fun summarizeSectors(')]
pred=s[s.index('internal fun predictSector('):s.index('// Require a single contiguous')]
res=paths['HunterResiduals.kt'].read_text();pol=res[res.index('    fun requiredEvents('):res.index('    /**\n     * Fixed temporal split')]
out=here/'ExactAliasDeps.kt';assert not out.exists();out.write_text('package com.synthesis.engine.xilon\nimport kotlin.math.*\n'+decl+sup+sc+pred+'\nobject HunterResiduals {\n'+pol+'}\n')
print(H(out.read_bytes()))
