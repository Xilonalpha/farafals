"""Recompute paired numerical endpoints from archived exact matched FITS receipts.
Does not read photometry or rerun detectors. No method is selected on B.
"""
import csv,collections,sys,hashlib
from pathlib import Path
repo=Path(sys.argv[1]);out=Path(sys.argv[2]);out.mkdir(parents=True,exist_ok=True)
R=repo/'repair_audit/planet_hunter'
inputs=set()
def tsv(f):
 inputs.add(f)
 return list(csv.DictReader(f.open(),delimiter='\t'))
def raw(f):
 inputs.add(f)
 return [r for r in csv.reader(f.open(),delimiter='\t') if r]
base={};table=[]
for sub in ['fresh','weak']:
 d=R/'independent-astropy-grid-20261222'/sub
 for b in tsv(d/'manifest.tsv'):
  assert b['tic'] not in base
  base[b['tic']]=b
 held={(r[0],r[1]):r for r in raw(d/'heldout-alias.tsv')}
 for n in tsv(d/'nominees.tsv'):
  table.append((n,held[(n['tic'],n['method'])]))
for d,nf,hf in [(R/'priority-hunter-20261222/wotan-blind','frozen-nominees.tsv','heldout.tsv'),
                (R/'unified-engine-20261222/tls-qats','tls-nominees.tsv','tls-heldout.tsv'),
                (R/'priority-hunter-20261222/sho-blind','nominees.tsv','heldout.tsv')]:
 for b in tsv(d/'manifest.tsv'):
  assert all(b[k]==base[b['tic']][k] for k in ['fileA','fileB','shaA','shaB','sectorA','sectorB'])
 held={(r[0],r[1]):r for r in raw(d/hf)}
 for n in tsv(d/nf):
  table.append((n,held[(n['tic'],n['method'])]))
assert len(base)==15 and len(table)==105
methods=collections.defaultdict(list)
records=[]
for n,h in table:
 b=base[n['tic']];direct=abs(float(n['period'])/float(b['reference_period'])-1)<.01;rep=h[6]=='true'
 gate=rep and h[11]=='true' and h[12]=='true' and h[13]=='false'
 eb=b['class'].startswith('EB')
 r=dict(tic=n['tic'],name=b['name'],class_label=b['class'],method=n['method'],
        reference_period=b['reference_period'],a_period=n['period'],a_epoch=n['epoch'],a_duration_days=n['duration_days'],
        direct_within_1pct=direct,b_status=h[2],b_covered=h[3],b_supported=h[4],b_control=h[5],
        b_repeat=rep,a_morphology_pass=h[11],b_morphology_pass=h[12],third_alias=h[13],scoped_numerical_pass=gate,
        is_eb_control=eb,fileA=b['fileA'],fileB=b['fileB'],shaA=b['shaA'],shaB=b['shaB'])
 records.append(r);methods[n['method']].append(r)
assert len({(r['tic'],r['method']) for r in records})==len(records)
def write(name,items):
 with (out/name).open('w') as f:
  w=csv.DictWriter(f,items[0].keys(),delimiter='\t',lineterminator='\n');w.writeheader();w.writerows(items)
write('same-fits-rows.tsv',records)
def summary(label,method,rows,union=False):
 p=[r for r in rows if not r['is_eb_control']];e=[r for r in rows if r['is_eb_control']]
 uniq=lambda seq,pred: {r['tic'] for r in seq if pred(r)}
 direct=uniq(p,lambda r:r['direct_within_1pct'])
 repeat=uniq(p,lambda r:r['direct_within_1pct'] and r['b_repeat'])
 accepted=uniq(p,lambda r:r['direct_within_1pct'] and r['scoped_numerical_pass'])
 ebpass=uniq(e,lambda r:r['scoped_numerical_pass'])
 return dict(panel=label,method=method,planet_hosts=len(uniq(p,lambda r:True)),eb_hosts=len(uniq(e,lambda r:True)),
             direct_periods=len(direct),direct_and_repeat=len(repeat),direct_repeat_morphology_alias=len(accepted),
             eb_repeat_morphology_alias=len(ebpass),accepted_planet_tics=','.join(sorted(accepted)),eb_pass_tics=','.join(sorted(ebpass)),
             interpretation='RETROSPECTIVE_UNION_NOT_A_DEPLOYED_PIPELINE' if union else 'SCOPED_NUMERIC_ENDPOINT_NOT_WORKER_ADMISSION')
full_methods=[m for m,v in methods.items() if len(v)==15];assert len(full_methods)==6
summary_rows=[summary('15_HOST_FULL',m,methods[m]) for m in full_methods]
summary_rows.append(summary('15_HOST_FULL','POSTHOC_OR_FULL_SIX',sum((methods[m] for m in full_methods),[]),True))
summary_rows.append(summary('15_HOST_FULL','POSTHOC_OR_ALL_AVAILABLE_INCLUDING_SUBSET_TLS_SHO',records,True))
for subset in ['TLS_FUSED_FULL','SHO_EVENT_GLS']:
 ids={r['tic'] for r in methods[subset]}
 for m in full_methods+[subset]:
  s=[r for r in methods[m] if r['tic'] in ids]
  assert len(s)==len(ids)
  summary_rows.append(summary(subset+'_MATCHED_SUBSET',m,s))
write('same-fits-summary.tsv',summary_rows)
(out/'INPUT_SHA256SUMS.txt').write_text(''.join(f"{hashlib.sha256(f.read_bytes()).hexdigest()}  {f.relative_to(repo)}\n" for f in sorted(inputs)))
print('verified exact A/B SHA matches; 105 matched method-host rows; six complete same-panel arms, subset TLS and SHO')
