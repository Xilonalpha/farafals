import json,pathlib,hashlib,struct,collections,math
P=pathlib.Path(__file__).parent;H=lambda b:hashlib.sha256(b).hexdigest();r=json.loads((P/'LOCAL_INDEPENDENT.json').read_text());assert H((P/'LOCAL_INPUT.bin').read_bytes())==r['input_sha256']
assert H((P/'HunterSecondaryModelShift.kt').read_bytes())=='05abde21370a31aa5be63910001ee8b69d86c7211c9ce656961e88760a356ccf'
assert H((P/'HunterSweetReview.kt').read_bytes())=='bcb5d6c6307042091fa540785e7afa5e4c3a4d67da0fbbb2c2a18ba3cc896bdb'
assert H((P/'RawExtract.kt').read_bytes())=='ddd1c2c2e102825b5435a89a88b0ae87a540437fe22de3f5f7e0da960b9e4810'
raw=(P/'KOTLIN.tsv').read_bytes();assert raw==(P/'KOTLIN.verify.tsv').read_bytes();seen=set();counts=collections.Counter();maxdiff=collections.defaultdict(float);summary=[]
def cmp(kind,got,expected):
 assert math.isfinite(got) and math.isfinite(expected);counts[kind+'_scalar_comparisons']+=1
 if struct.pack('>d',got)==struct.pack('>d',expected):counts[kind+'_exact_binary64']+=1
 else:counts[kind+'_non_bit_exact']+=1;assert abs(got-expected)<=1e-8*max(1,abs(expected))
 maxdiff[kind]=max(maxdiff[kind],abs(got-expected))
for line in raw.decode().splitlines():
 i,kind,side,*rest=line.split('\t');i=int(i);case=r['cases'][i]
 if kind=='SHIFT':
  key=(i,kind,side);expected=case['stored']['secondaryModelShift'][side]
  vals=dict(zip(['phase','depthPpm','conditionalWhiteErrorPpm','inside','outside'],map(float,rest),strict=True))
  assert vals['phase']==expected['phase']
  for k in ('inside','outside'):assert int(vals[k])==expected[k];counts['exact_integer_counts']+=1
  for k in ('phase','depthPpm','conditionalWhiteErrorPpm'):cmp(kind,vals[k],expected[k])
 else:
  j,*a=rest;j=int(j);key=(i,kind,side,j);expected=case['stored']['sweetReview'][side][0]['fits'][j]
  vals=dict(zip(['nominalPeriodDays','effectiveFitPeriodDays','amplitudePpm','residualScaleErrorPpm','nominalAmplitudeRatioNotCalibrated','outOfTransitRows'],map(float,a),strict=True))
  assert int(vals['outOfTransitRows'])==expected['outOfTransitRows'];counts['exact_integer_counts']+=1
  for k in vals:
   if k!='outOfTransitRows':cmp(kind,vals[k],expected[k])
 assert key not in seen;seen.add(key)
assert len(seen)==16 and counts['SHIFT_scalar_comparisons']==12 and counts['SWEET_scalar_comparisons']==60
for i,c in enumerate(r['cases']):
 s=c['stored']['secondaryModelShift'];a=s['A'];b=s['B_fixedASecondaryPhase']
 summary.append({'clock_index':i,'A_centers_evaluated':c['A_evaluated_centers'],'A_distinct_memberships':c['A_distinct_window_memberships'],'A_estimable_centers':c['A_estimable_centers'],'A_positive_centers':c['A_positive_centers'],'A_selected_secondary_phase':a['phase'],'A_conditional_ratio':a['depthPpm']/a['conditionalWhiteErrorPpm'],'B_fixed_A_phase_conditional_ratio':b['depthPpm']/b['conditionalWhiteErrorPpm'],'same_A_B_phase':a['phase']==b['phase'],'B_never_optimized':True})
out={'scope':'ACTUAL_RECONSTRUCTION_OF_OBSERVED_SECONDARY_PHASE_AND_SWEET_LANES_NOT_FULL_FAMILY_OR_FAP','physical_FITS_pairs':1,'distinct_A_clocks':2,'raw_cadences':59222,'receipt_occurrences':r['occurrences'],'original_kotlin_blobs':{'HunterSecondaryModelShift.kt':'415fc8be138277b5ba41d9fddf5fd106524c8397','HunterSweetReview.kt':'6a30f169528594a94912169204ff5c19b81eae66'},'identical_at_two_exact_writer_builds':True,'exact_Kotlin_comparison_counts':dict(counts),'max_absolute_difference':dict(maxdiff),'independent_phase_membership_and_sweet_lstsq_matches':True,'summary':summary,'A_total_centers':sum(c['A_evaluated_centers']for c in r['cases']),'local_input_sha256':r['input_sha256'],'kotlin_output_sha256':H(raw),'FAP':None,'FPP':None,'NFPP':None,'certified_independent_nulls':0}
print(json.dumps(out,indent=2,sort_keys=True,allow_nan=False))
