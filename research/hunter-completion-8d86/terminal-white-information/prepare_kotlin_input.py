"""Pack only exact already-public A score rows for the independent JVM arithmetic test."""
import json,zipfile,hashlib,sys
from pathlib import Path
p=Path(sys.argv[1]);H=lambda b:hashlib.sha256(b).hexdigest()
raw=(p/'terminal-white-information/RESULT.json').read_bytes();assert H(raw)=='c6243d857e3986cd9874625e2332e6c4227ef7b13c85b5ea143cfbc26e13a1b4'
r=json.loads(raw);L=json.loads((p/'OBSERVED_TERMINAL_VECTOR.json').read_bytes());native={(v['tic'],v['pass'],v['lane'],v['rank']):v for v in L['rows'] if v['lane']=='NATIVE'}
assert len(native)==48
zips={15363900:'actual-app-success.zip',231717326:'exact-app-residual-success.zip',259377017:'exact-app-residual-success.zip'}
print('kind\traw\tW\tdepth\terror\tsnr\texpected')
for v in r['rows']:
 k=(v['tic'],v['pass'],v['lane'],v['rank'])
 if v['lane']=='NATIVE':
  q=native[k]
  with zipfile.ZipFile(p/zips[v['tic']]) as z:
   root='terminal-output/custody/' if v['tic']==15363900 else f'terminal-output/{v["tic"]}/custody/'
   n=next(n for n in z.namelist() if n.startswith(root+'reviews/') and n.endswith('/'+q['review_sha256']+'.json'));b=z.read(n);assert H(b)==q['review_sha256'];d=json.loads(b)['diagnostic']
   if 'candidateRawJson' in d:assert H(d['candidateRawJson'].encode())==d['candidateBytesSha256'];d=json.loads(d['candidateRawJson'])
   a=next(x for x in d['astropyBls']['trialOutcomes'] if x['rank']==v['rank']);assert H(a['aSealPayload'].encode())==q['A_seal_sha256'];g=a['discoveryScore']['geometry'];assert g['logLikelihood']==v['A_score_raw']
   vals=[g['relativeDepth'],g['conditionalDepthError'],g['conditionalSnr']]
  kind='NATIVE_TWO_LEVEL'
 elif v['lane']=='COHERENT_DIRECT':
  kind='COHERENT_SEPARATE_BASELINES';vals=['NA']*3
 else:
  kind='KOTLIN_TWO_LEVEL';vals=['NA']*3
 print('\t'.join(map(str,[kind,v['A_score_raw'],v['total_inverse_variance'],*vals,v['conditional_delta_chi2']])))
