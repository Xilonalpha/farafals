from pathlib import Path
import json,csv,hashlib
p=Path(__file__).resolve().parent;raw=(p/'RESULT.json').read_bytes();d=json.loads(raw)
H=lambda b:hashlib.sha256(b).hexdigest()
cols=['tic','sector','comparison','index','durationCadences','representation','train_windows','test_windows','train_finite','test_finite','test_missing','rectangle_inside','position_hull_inside','centroid_hull_inside','both_hulls_and_rectangle_inside','hull_disagreements','status']
f=p/'COMPARISONS.tsv'
with f.open('w',newline='') as h:
 w=csv.writer(h,delimiter='\t',lineterminator='\n');w.writerow(cols)
 for q in d['rows']:w.writerow([q.get(k) for k in cols])
s={k:v for k,v in d.items() if k!='rows'};s.update(result_sha256=H(raw),comparisons_sha256=H(f.read_bytes()),summary_full_zero=[])
for rep in ('absolute','relative','range'):
 z=[r for r in d['rows'] if r['representation']==rep];s['summary_full_zero'].append(dict(representation=rep,comparisons=len(z),full=sum(r['both_hulls_and_rectangle_inside']==r['test_windows'] for r in z),zero=sum(r['both_hulls_and_rectangle_inside']==0 for r in z),max_fraction=max(r['both_hulls_and_rectangle_inside']/r['test_windows'] for r in z)))
(p/'SUMMARY.json').write_text(json.dumps(s,sort_keys=True,indent=2,allow_nan=False)+'\n')
print(H(raw),H(f.read_bytes()),H((p/'SUMMARY.json').read_bytes()))
