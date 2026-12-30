import json,pathlib,hashlib,struct,collections
P=pathlib.Path(__file__).parent;H=lambda b:hashlib.sha256(b).hexdigest();r=json.loads((P/'LOCAL_EXPECTED.json').read_text());assert H((P/'LOCAL_INPUT.bin').read_bytes())==r['input_sha256'];assert H((P/'HunterTransitCoverageReview.kt').read_bytes())=='80b94a819c3c77308b2f6b4dcae6d22410f0c8343fecc463eff51ddd6a357705'
raw=(P/'KOTLIN.tsv').read_bytes();assert raw==(P/'KOTLIN.verify.tsv').read_bytes();rows={(x['case'],x['side']):x for x in r['rows']};assert len(rows)==8;seen=set();events=set();counts=collections.Counter()
def same(a,b):
 assert struct.pack('>d',float(a))==struct.pack('>d',float(b));counts['exact_binary64']+=1
def integer(a,b):
 assert int(a)==b;counts['exact_integer_fields']+=1
for line in raw.decode().splitlines():
 idx,side,kind,*v=line.split('\t');k=(int(idx),side);e=rows[k]['expected']
 if kind=='SUMMARY':
  assert k not in seen;seen.add(k);n,epoch,coverage,bins,ne=v
  integer(n,e['cadences']);same(epoch,e['equivalentEpochBtjd']);same(coverage,e['phaseCoverage'])
  for a,b in zip(bins.split(','),e['phaseBinCounts'],strict=True):integer(a,b)
  integer(ne,len(e['sampledEventsRubble']))
 else:
  j,center,m,ratio=v;j=int(j);assert (k,j)not in events;events.add((k,j));t=e['sampledEventsRubble'][j]
  same(center,t['centerBtjd']);integer(m,t['sampledCadenceCentersWithinTwoDurations'])
  if t['observedToExpectedCadenceRatio'] is None:assert ratio=='NULL';counts['exact_unavailable_ratios']+=1
  else:same(ratio,t['observedToExpectedCadenceRatio'])
assert set(rows)==seen and len(events)==sum(len(x['expected']['sampledEventsRubble'])for x in r['rows'])
summary=[]
for k,x in sorted(rows.items()):
 e=x['expected'];rr=[v['observedToExpectedCadenceRatio']for v in e['sampledEventsRubble']if v['observedToExpectedCadenceRatio']is not None]
 summary.append({'case':k[0],'side':k[1],'pass':x['pass'],'cadences':e['cadences'],'phase_coverage':e['phaseCoverage'],'phase_bin_counts':e['phaseBinCounts'],'sampled_event_count':len(e['sampledEventsRubble']),'available_ratio_count':len(rr),'minimum_observed_expected_ratio':min(rr)if rr else None,'maximum_observed_expected_ratio':max(rr)if rr else None})
out={'scope':'ACTUAL_RECONSTRUCTED_PERIODIC_CADENCE_COVERAGE_NOT_EXPOSURE_COMPLETENESS_OR_FAP','exact_source_git_blob':'c786cb80f3c0a1266a6b4a49c571b4b5f33bd39e','identical_at_three_exact_writer_builds':True,'compiled_original_Kotlin_math_with_local_JSON_value_sink':True,'not_actual_android_JSON_runtime':True,'physical_pairs':r['physical_pairs'],'distinct_route_clocks':r['unique_cases'],'receipt_occurrences':r['receipt_occurrences'],'cadence_instances':sum(x['expected']['cadences']for x in r['rows']),'sampled_event_instances':len(events),'exact_comparison_counts':dict(counts),'independent_all_fields_match':True,'cases':summary,'local_input_sha256':r['input_sha256'],'kotlin_output_sha256':H(raw),'FAP':None,'FPP':None,'NFPP':None,'certified_independent_nulls':0}
print(json.dumps(out,indent=2,sort_keys=True,allow_nan=False))
