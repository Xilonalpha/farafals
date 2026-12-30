import json,pathlib,hashlib,struct,math
P=pathlib.Path(__file__).parent;H=lambda b:hashlib.sha256(b).hexdigest()
raw=(P/'LOCAL_INDEPENDENT.json').read_bytes();r=json.loads(raw);assert H((P/'LOCAL_INPUT.bin').read_bytes())==r['input_sha256']
assert H((P/'HunterFixedBoxHarmonicReview.kt').read_bytes())=='1e52c0626fecebee01bece4815f265999bcc0bec376e54aa4d65e8fa6da940ec'
lines=(P/'KOTLIN.tsv').read_text().splitlines();assert len(lines)==3 and lines[-1]==r['group_review']=='NOT_ALL_FAVOR_HARMONIC';assert (P/'KOTLIN.tsv').read_bytes()==(P/'KOTLIN.verify.tsv').read_bytes()
metrics=['boxDepthPpm','boxConditionalWhiteErrorPpm','harmonicAmplitudePpm','harmonicMinusBoxWhiteLogLikelihood'];summary=[];values=0
for line,row in zip(lines[:2],r['rows'],strict=True):
 side,n,k,*v=line.split('\t');assert side==row['side'] and int(n)==row['rows'] and int(k)==row['inTransitRows']
 got=dict(zip(metrics,map(float,v),strict=True));expected=row['archived']
 for key in metrics:
  assert struct.pack('>d',got[key])==struct.pack('>d',expected[key]);values+=1
  assert abs(got[key]-row['independent'][key])<1e-7*max(1,abs(got[key]))
 summary.append({'side':side,'rows':int(n),'in_transit_count':int(k),'exact_binary64_metrics':len(metrics),'harmonic_minus_box_white_log_likelihood':got[metrics[-1]],'independent_absolute_differences':{k:abs(got[k]-row['independent'][k])for k in metrics}})
out={'scope':'ONE_PUBLIC_FIXED_A_CLOCK_HARMONIC_REVIEW_RECONSTRUCTED_NOT_FULL_FAMILY_OR_FAP','receipt_occurrences':len(r['review_receipt_digests']),'distinct_physical_FITS_pairs':1,'exact_writer_builds':sum(b['source_exact_git_commit']is not None for b in r['writer_builds']),'host_only_writer_builds':sum(b['source_exact_git_commit']is None for b in r['writer_builds']),'compiled_original_source_git_blob':'dc6f6ccca4bd7c3c3494deb8f9c8ad6dd0a1cca3','same_exact_blob_at_two_writer_commits':True,'exact_binary64_metrics_total':values,'rows_total':sum(x['rows']for x in summary),'in_transit_total':sum(x['in_transit_count']for x in summary),'sides':summary,'archived_and_reconstructed_group_status':lines[-1],'fixed_A_clock_no_B_optimization':True,'local_input_sha256':r['input_sha256'],'kotlin_output_sha256':H((P/'KOTLIN.tsv').read_bytes()),'source_archive_sha256':r['source_pins'],'archived_receipt_sha256':r['review_receipt_digests'],'FAP':None,'FPP':None,'NFPP':None,'certified_independent_nulls':0}
print(json.dumps(out,sort_keys=True,indent=2,allow_nan=False))
