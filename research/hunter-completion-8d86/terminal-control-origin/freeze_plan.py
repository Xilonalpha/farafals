"""Fix the complete already-visited sealed and standard route roster without reading B photometry."""
import hashlib,json,zipfile,sys
from pathlib import Path
p=Path(sys.argv[1]);H=lambda b:hashlib.sha256(b).hexdigest();d=p/'terminal-control-origin'
raw=(p/'OBSERVED_TERMINAL_VECTOR.json').read_bytes();assert H(raw)=='1c92d66586d2644d46400f461d3936b9ba5a540dd586f823d216d91f458648c4';L=json.loads(raw)
official=(p/'dvr-metadata/SPOC_DVR_RESULT.json').read_bytes();assert H(official)=='3b378828ab1a34d881fde166b70c8284c942e62f99bcd3badb72854ca74fded3';O=json.loads(official)
app=p/'exact-app-residual-success.zip';assert H(app.read_bytes())=='44c80870a5fd78a5dc51c625227742ae1be07ba5868339d0a071fa4f8ff882e0'
rows=[]
with zipfile.ZipFile(app) as z:
 for tic in (231717326,259377017):
  root=f'terminal-output/{tic}/custody/';r=json.loads(z.read(root+'terminal-receipt.json'));m=json.loads(z.read(root+'manifest.json'));assert H(z.read(root+'terminal-receipt.json'))==m['terminalReceiptSha256']
  P=next(x for x in r['verifiedProducts'] if x['lane']=='FITS_B');sec=P['sector'];official_events=[x for x in O['events'] if x['tic']==str(tic) and x['sector']==sec];assert len(official_events)==(1 if tic==231717326 else 3)
  for v in L['rows']:
   if v['tic']!=tic or v['lane'] not in ('NATIVE','KOTLIN_ALTERNATE','STANDARD_DIRECT'):continue
   n=next(n for n in z.namelist() if n.startswith(root+'reviews/') and n.endswith('/'+v['review_sha256']+'.json'));body=z.read(n);assert H(body)==v['review_sha256'];review=json.loads(body);d=review['diagnostic']
   if 'candidateRawJson' in d:assert H(d['candidateRawJson'].encode())==d['candidateBytesSha256'];d=json.loads(d['candidateRawJson'])
   if v['lane']=='NATIVE':
    x=next(x for x in d['astropyBls']['trialOutcomes'] if x['rank']==v['rank']);assert x['aSealSha256']==v['A_seal_sha256'];b=x['box'];q=[b['periodDays'],b['epochBtjd'],b['durationHours'],b['relativeDepth']*1e6];c=[b['coveredB'],b['supportedB'],b['controlB']];controls=b['B_phaseControls']
   elif v['lane']=='KOTLIN_ALTERNATE':
    x=next(x for x in d['alternateRankOutcomes'] if x['rank']==v['rank']);assert x['aSealSha256']==v['A_seal_sha256'];b=x['box'];q=[b['trialPeriodDays'],b['epochBtjd'],b['durationHours'],b['depthPpm']];c=[b['holdoutCovered'],b['holdoutSupported'],b['holdoutControlHits']];controls=b['B_phaseControls']
   else:
    if 'period' in d:q=[d['period'],d['epoch'],d['duration'],d['depth']]
    else:b=d['dominantTrial'];q=[b['trialPeriodDays'],b['epochBtjd'],b['durationHours'],b['depthPpm']]
    t=next((x['detail'] for x in r['analysisLaneTrace']['lanes'] if x['lane']=='STANDARD_FIXED_B_AND_MORPHOLOGY' and x['pass']==v['pass'] and 'B_covered' in x.get('detail',{})),None)
    if t:
     c=[t['B_covered'],t['B_supported'],t['B_controlHits']];controls=t.get('B_phaseControls')
    else:
     b=d['dominantFixedBReview'];c=[b['covered'],b['supported'],b['control']];controls=None
   import struct
   assert [struct.pack('>d',a).hex() for a in q[:3]]==v['clock_binary64']
   if controls is not None:assert [x['percent'] for x in controls]==[25,50,75]
   rows.append({'tic':tic,'pass':v['pass'],'lane':v['lane'],'rank':v['rank'],'review_sha256':v['review_sha256'],'seal_sha256':v.get('A_seal_sha256'),'B_fits_sha256':P['sha256'],'clock_P_E_H_depthPpm':q,'expected_primary_and_control_max':c,'expected_phase_control_counts':[[x['covered'],x['hits']] for x in controls] if controls is not None else None,'official_event_clocks':[{k:x[k] for k in ('tic','sector','tce','fit','xml_sha256')} for x in official_events]})
assert len(rows)==95,(len(rows))
print(json.dumps({'scope':'POSTHOC_PUBLIC_ACTUAL_FIXED_CONTROL_HIT_ATTRIBUTION_NOT_NULL_CERTIFICATION','plan_rule':'all sealed native/alternate and standard direct routes in the two existing public regressions; no selection on B score or hit location','official_events_sha256':H(official),'ledger_sha256':H(raw),'rules':'replay original per-window gate, verify archived counts, preserve every primary/control hit; compare nominal fixed timing overlap against exact B official TCE events; report proximity to observed time gaps, flag counts without pretending causal identification or independent events','budget':'95 existing clocks x 4 original phases, only two already-retained B products; no new fit/detection','rows':rows,'protected_access':False,'FAP':None},sort_keys=True,allow_nan=False,indent=2))
