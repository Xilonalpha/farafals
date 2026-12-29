"""Extract unmodified original native detrending and mono functions; materialize six public inputs."""
import hashlib,json,struct,sys
from pathlib import Path
import numpy as np
H=lambda b:hashlib.sha256(b).hexdigest()
here=Path(__file__).resolve().parent;base=here.parent.parent
p=(here/'PLAN.json').read_bytes();assert H(p)=='bef3ecdbc7d4af9ebf44a78850afc2c3475c7989977bc8121669250277c1a0d6';plan=json.loads(p)
source=(base/'public-regression-toi270/nuisance/TessFitsLightCurveEngine.kt').read_bytes();assert H(source)==plan['original_engine_sha256'];s=source.decode()
decl=s[s.index('data class RawFitsCadence('):s.index('data class BlsPeriodogramPoint(')]
trend=s[s.index('    internal fun detrendLightCurve('):s.index('    /** A fitted box at a chosen trial frequency;')]
mono=s[s.index('// Require a single contiguous, bracketed depression with independent timestamps.'):]
assert mono.count('internal fun measureIsolatedDip(')==1 and mono.rstrip().endswith('}')
for name,body in [('ExactMono.kt','package com.synthesis.engine.xilon\nimport kotlin.math.*\n'+decl+trend+mono)]:
 out=here/name; assert not out.exists();out.write_text(body)
repo=here.parent/'exactrepo/research/hunter-completion-8d86';sys.path.insert(0,str(repo))
import audit_pairs
assert H(Path(audit_pairs.__file__).read_bytes())=='4bc38fbee8652c57f52cf3e84f564b9ebd1a68901af4dcf1da5d3bc3328aa661'
inputs=[]
for q in plan['records']:
 p=base/q['root']/'terminal-output/custody/fits'/(q['digest']+'.fits')
 obs,_=audit_pairs.fits([str(q['tic']),str(q['sector']),q['digest'],str(p)])
 assert len(obs[0])==q['rawCadences'] and all(np.isfinite(a).all() for a in obs)
 raw=struct.pack('>i',len(obs[0]))+np.column_stack(obs).astype('>f8').tobytes()
 name=f"{q['tic']}-{q['sector']}.bin";out=here/name;assert not out.exists();out.write_bytes(raw)
 inputs.append(dict(**q,filename=name,input_sha256=H(raw)))
result={'scope':plan['scope'],'plan_sha256':H((here/'PLAN.json').read_bytes()),'extraction_sha256':H((here/'ExactMono.kt').read_bytes()),'inputs':inputs}
out=here/'INPUTS.json';assert not out.exists();out.write_text(json.dumps(result,sort_keys=True,indent=2)+'\n');print(H(out.read_bytes()))
