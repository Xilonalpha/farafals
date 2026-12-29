"""Lossless compact Kotlin morphology rows, coverage and reproducibility digest summary."""
import hashlib,json,collections,csv,math
from pathlib import Path
here=Path(__file__).resolve().parent
H=lambda b:hashlib.sha256(b).hexdigest()
raw=(here/'KOTLIN.json').read_bytes();k=json.loads(raw);indraw=(here/'RESULT.json').read_bytes();r=json.loads(indraw)
assert len(r['details'])==280 and r['worker_boolean_matches']==280 and not r['worker_mismatches'] and H(raw)==r['kotlin_sha256']
metrics=['oddDepthPpm','evenDepthPpm','oddEvenSigmaDiff','secondaryDepthPpm','secondarySnr','secondaryErrorPpm']
coverage=['oddEvents','evenEvents','secondaryEvents','outsideRows','estimatedCorrelation']
with (here/'MEASUREMENTS.tsv').open('w',newline='') as f:
 w=csv.writer(f,delimiter='\t',lineterminator='\n');w.writerow(['planIndex','TIC','pass','lane','rank','side','status','veto','archivedVeto',*metrics,*coverage])
 for i,x in enumerate(r['details']):
  q=k['results'][i//2]['sides'][i%2];assert q['side']==x['side']
  w.writerow([x['index'],x['tic'],x['pass_number'],x['lane'],x['rank'],x['side'],q['evidenceStatus'],q['passesVeto'],q['archivedVeto'],*[q[z] for z in metrics],*[x['coverage'][z] for z in coverage]])
states={s:{'count':sum(x['independent']['evidenceStatus']==s for x in r['details']),'fewer_than_two_events_in_required_group':sum(x['independent']['evidenceStatus']==s and min(x['coverage'][j] for j in coverage[:3])<2 for x in r['details'])}for s in sorted(r['states'])}
out={a:b for a,b in r.items() if a!='details'}
out.update(result_sha256=H(indraw),plan_sha256=H((here/'PLAN.json').read_bytes()),measurements_sha256=H((here/'MEASUREMENTS.tsv').read_bytes()),coverage_by_status=states,paired_states=[dict(A=a,B=b,n=n) for (a,b),n in sorted(collections.Counter(tuple(x['independent']['evidenceStatus'] for x in r['details'][i:i+2]) for i in range(0,len(r['details']),2)).items())],null_metrics=280*len(metrics)-r['numeric_measurements_checked'])
assert states['MORPHOLOGY_UNAVAILABLE_OR_INVALID']==dict(count=40,fewer_than_two_events_in_required_group=40)
(here/'AGGREGATE.json').write_text(json.dumps(out,sort_keys=True,indent=2,allow_nan=False)+'\n')
print(H((here/'AGGREGATE.json').read_bytes()))
