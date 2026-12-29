import json,sys,hashlib,math,struct
from pathlib import Path
p=Path(sys.argv[1]);H=lambda b:hashlib.sha256(b).hexdigest()
raw=(p/'RESULT.json').read_bytes();assert H(raw)=='7380dbd86e64665ca1eb4b72ff4aa100f08b01558ec0326284adf08fb86032ce'
r=json.loads(raw)
events={(c['tic'],c['pass'],ph['phase_percent'],v['cycle']):v for c in r['cases'] for ph in c['phases'] for v in ph['events'] if v['state']=='PAIRED_COVERED_EVENT'}
assert len(events)==125;matched=0;exact=0;maxerr=0.
for line in (p/'KOTLIN.tsv').read_text().splitlines():
 s=line.split('\t');k=tuple(map(int,s[:4]));v=events.pop(k)
 assert list(map(int,s[4:9]))==[v[q] for q in ['standard_rows','native_rows','common_rows','standard_only','native_only']]
 assert s[9:11]==[str(v[q]).lower() for q in ['standard_hit','native_hit']]
 assert list(map(int,s[11:13]))==[v[q] for q in ['standard_individually_supported_rows','native_individually_supported_rows']]
 a=list(map(float,s[13:]));b=[v[q] for q in ['standard_drop_sum','native_drop_sum','standard_required_drop_sum','native_required_drop_sum','common_row_baseline_delta','native_added_drop','standard_removed_drop','drop_delta']]
 assert len(a)==len(b)==8
 for x,y in zip(a,b):
  assert math.isclose(x,y,rel_tol=1e-10,abs_tol=1e-12)
  matched+=1;exact+=struct.pack('>d',x)==struct.pack('>d',y);maxerr=max(maxerr,abs(x-y))
assert not events and matched==1000
print(json.dumps({'scope':'ORIGINAL_KOTLIN_GATE_OBSERVER_PAIRED_MEMBERSHIP_PARITY_NOT_FAP','paired_events':125,'numeric_operands_matched':matched,'binary64_exact_operands':exact,'max_absolute_error':maxerr,'input_receipt_sha256':H(raw),'KOTLIN_tsv_sha256':H((p/'KOTLIN.tsv').read_bytes()),'FAP':None,'protectedAccess':False},sort_keys=True,indent=2))
