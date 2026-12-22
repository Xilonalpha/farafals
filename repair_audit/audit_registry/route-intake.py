"""Reproducible routing of the entire intake. No inferred verdicts."""
import csv, re, collections
from pathlib import Path
p=Path(__file__).parent
rows=list(csv.DictReader((p/'science-audit.tsv').open(),delimiter='\t'))
assert len(rows)==len(set(r['id'] for r in rows))==1276
routes=[
 ('purchases',r'billing|trial|pro\b|subscription|purchase|sku'),
 ('privacy_transport',r'api.?key|chei api|parol|token|secur|failover|plaintext|prompt|html http'),
 ('android',r'\bui\b|ecran|font|localiz|traduc|compose|dialog|grafic|badge|navig|canvas|viewport|workmanager|notification|horizon|camera|fov'),
 ('storage',r'room|dao|memorie|\bram\b|cache|sqlite|disc|spool|migra|persist|duplic|index|pagin|atomic|fi[sș]ier'),
 ('export',r'export|csv|pdf|json|raport|document'),
 ('astronomy',r'tic|toi|koi|nasa|fits|tess|bls|flux|period|perioad|star|planet|orbita|tranzit|transit|astro|gaia|jwst|roman|mast|epoc|sector|fotometr|kelvin|snr|sde|fap'),
 ('temporal',r'timp|timestamp|utc|date.obs|calendar|time|btjd'),
 ('numerical',r'nan|infinit|incertitud|precizi|calcul|rotunj|formula|unitat|zero|overflow'),
 ('runtime',r'cancel|anular|timeout|exception|eroare|concur|async|coroutine|thread')]
counts=collections.Counter()
with (p/'routing.tsv').open('w') as f:
 w=csv.writer(f,delimiter='\t',lineterminator='\n')
 w.writerow(['id','state','action','source_or_topics','shared_evidence_or_intake'])
 for r in rows:
  desc=r['intake_description']
  state=r['verification_state']
  group=r['source_resolution']=='GROUP_ONLY'
  tags=[name for name,pattern in routes if re.search(pattern,desc,re.I)]
  if state.startswith('VERIFIED_'):action='preserve_regression'
  elif group:action='recover_individual_source'
  elif state=='NEEDS_EXPERIMENT':action='experiment'
  elif state=='PARTIALLY_VERIFIED':action='verify_remaining_scope'
  elif desc.startswith('Protectie'):action='check_assertions'
  elif desc.startswith(('Validare','Test insuficient','Limitare')):action='review_coverage'
  else:action='inspect_code'
  evidence=r['test'] or (desc if group else r['id'])
  w.writerow([r['id'],state,action,desc if group else ','.join(tags) or 'manual',evidence])
  counts[action]+=1
print(counts)
