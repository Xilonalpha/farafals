"""Audit NEW actual worker artifact against earlier independently reconstructed ordered operands.
No protected inputs or new data. Missing or unmatched sequences remain unverified."""
import json,zipfile,hashlib,sys,pathlib,collections,re,math
P=pathlib.Path(__file__).parent;R=P.parent;H=lambda b:hashlib.sha256(b).hexdigest()
pins={
'coherent':('terminal-coherent-template-replay/RESULT.json','733ed39ade621e4aa43714a5da23c2205c4efa6caace6c30f445d2eb6665e942'),
'secondary':('terminal-secondary-capture/RESULT.json','d11d82296fc89688956d93ab1db33f0c9ad03ae54a1b51d509ce957a4f5b9613'),
'noise':('terminal-noise-capture/RESULT.json','39baa2446987dc0814b157b538801a85db252679faef470dc6804422c90e34fa')}
scopes={'ACTUAL_A_SECONDARY_CENTER_VISITS_NOT_CALIBRATED_FAP':'secondary','DISCOVERY_A_ONLY_ORDERED_NOISE_TRIAL_CUSTODY':'noise','COHERENT_A_ONLY_SIGNED_TEMPLATE_CUSTODY_NOT_CALIBRATION':'coherent'}
expected={}
for kind,(name,sha) in pins.items():
 raw=(R/name).read_bytes();assert H(raw)==sha;rows=json.loads(raw)['cases'];key={'coherent':'ordered_trace_sha256','secondary':'ordered_A_words_sha256','noise':'ordered_trials_sha256'}[kind]
 expected[kind]={v[key]:v for v in rows};assert len(expected[kind])==len(rows)
path=pathlib.Path(sys.argv[1]); expected_sha=sys.argv[2];expected_head=sys.argv[3]
rawsha=H(path.read_bytes());assert rawsha==expected_sha
z=zipfile.ZipFile(path);assert z.testzip()is None and len(z.namelist())==len(set(z.namelist()))
def walk(v):
 if isinstance(v,list):
  for x in v:yield from walk(x)
 elif isinstance(v,dict):
  yield v
  for k,x in v.items():
   if k=='candidateRawJson'and isinstance(x,str):
    assert H(x.encode())==v['candidateBytesSha256'];yield from walk(json.loads(x))
   else:yield from walk(x)
old=R/'exact-app-cumulative-replay/new.zip';assert H(old.read_bytes())=='723c99ba0769ed1339a648472335999b550783b6f26a593fff28cb3c057d0d18';previous=zipfile.ZipFile(old)
stats={};keys=collections.defaultdict(dict);occ=collections.Counter();same=collections.Counter()
for t in ('231717326','259377017'):
 p=f'terminal-output/{t}/custody/';st=json.loads(z.read(f'terminal-output/{t}/result.json'));assert st['exactWriterCommit']==expected_head and st['actualGradleAppBytecode'] and st['resumedWithoutAdditionalSourceCalls'] and not st['calibrationEligible']
 a=json.loads(previous.read(p+'terminal-receipt.json'));b=json.loads(z.read(p+'terminal-receipt.json'))
 assert H(z.read(p+'terminal-receipt.json'))==st['terminalReceiptSha256']
 assert a['verifiedProducts']==b['verifiedProducts'] and a['workerScientificDecision']==b['workerScientificDecision']
 for kind in ('ordered-grid-v1','ordered-window-counts-v1','native-rank-status-v2','coherent-original-grid-v1'):
  aa={n for n in previous.namelist()if n.startswith(p+kind+'/')and not n.endswith('/')};bb={n for n in z.namelist()if n.startswith(p+kind+'/')and not n.endswith('/')};assert aa==bb and all(previous.read(n)==z.read(n)for n in aa);same[kind]+=len(aa)
 for n in [p+'terminal-receipt.json']+[n for n in z.namelist()if n.startswith(p+'reviews/')and n.endswith('.json')]:
  data=z.read(n)
  if '/reviews/' in n:assert H(data)==pathlib.Path(n).stem
  for v in walk(json.loads(data)):
   k=scopes.get(v.get('scope'))
   if k is None:continue
   assert v['calibrationEligible'] is False
   if k=='secondary':
    dg=v['orderedAOperandsSha256'];n0=v['visitedCenters'];assert n0==v['finiteCenters']+v['unavailableCenters']+v['nonrepresentableCenters'] and v['recordBytes']==41 and v['nominationUsesHoldoutFlux'] is False
   elif k=='noise':
    dg=v['orderedTrialsSha256'];n0=v['visited'];assert n0==v['finite']+v['unavailable'] and v['nominationUsesHoldoutFlux'] is False
   else:
    dg=v['orderedSha256'];n0=v['visited'];assert n0==v['finite']+v['structurallyUnavailable']+v['nonrepresentable'] and v['recordBytes']==37
   assert re.fullmatch('[0-9a-f]{64}',dg);occ[k]+=1
   oldv=expected[k].get(dg)
   if oldv:
    if k=='coherent':
     assert n0==oldv['visited_templates'] and v['finite']==oldv['finite_templates'] and v['positive']==oldv['positive_templates'] and v['minSigned']==oldv['min_signed'] and v['maxSigned']==oldv['max_signed']
    elif k=='secondary':
     assert n0==oldv['actual_center_words'] and v['finiteCenters']==oldv['finite'] and v['unavailableCenters']==oldv['unavailable'] and v['nonrepresentableCenters']==oldv['nonrepresentable'] and v['positiveDepthCenters']==oldv['positive_depth'] and v['minimumFiniteSignedContrast']==oldv['min_signed_ratio'] and v['maximumFiniteSignedContrast']==oldv['max_signed_ratio']
    else:
     assert n0==oldv['trials'] and v['finite']==n0-oldv.get('unavailable',0) and v['outsidePrimarySeriesSha256']==oldv['input_sha256'] and v['rows']==oldv['rows']
   key=(t,dg);new=keys[k].setdefault(key,dict(visited=n0,previous_independent_digest_match=oldv is not None,receipt_status=v.get('status')))
   assert new['visited']==n0
 stats[t]={'scientificDecision':st['decision'],'endpoint':b['terminalFamilyEndpoint']['status'],'calibrationEligible':False}
out=dict(scope='ACTUAL_NEW_CUSTODY_WITH_PRIOR_INDEPENDENT_DIGEST_JOIN_NOT_CALIBRATION',new_archive_sha256=rawsha,old_archive_sha256=H(old.read_bytes()),exactHead=expected_head,unchanged_binary_archives=dict(same),receipt_occurrences=dict(occ),unique_digest_by_target={k:len(v)for k,v in keys.items()},independently_preverified_digest_matches={k:sum(r['previous_independent_digest_match']for r in v.values())for k,v in keys.items()},unmatched_digest_count={k:sum(not r['previous_independent_digest_match']for r in v.values())for k,v in keys.items()},unique_visited_by_target={k:sum(r['visited']for r in v.values())for k,v in keys.items()},stats=stats,independent_nulls_certified=0,FAP=None,FPP=None,NFPP=None,protected_access=False)
print(json.dumps(out,sort_keys=True,indent=2))
