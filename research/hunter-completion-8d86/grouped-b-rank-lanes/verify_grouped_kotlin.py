"""Check original Kotlin grouped reference output against independently dense-verified numerical result."""
import json,numpy as np,hashlib,sys
from pathlib import Path
p=Path(sys.argv[1]);H=lambda b:hashlib.sha256(b).hexdigest();raw=(p/'GROUPED_KOTLIN_RESULT.tsv').read_bytes();jraw=(p/'GROUPED_B_RESULT.json').read_bytes();assert H(jraw)=='57c8d0c2c00c3dee5ed0ad0d3a91443b05215b09303cc34ed7d1782e292b1642';j=json.loads(jraw);lookup={(x['pass'],0 if x['lane']=='NATIVE' else 1,x['rank'],m['model']):(x,m) for x in j['rows'] for m in x['models']};maxerr=np.zeros(4);finite=0;counts=0;seen=set()
for row in raw.decode().splitlines():
 fields=row.split('\t');k=tuple(map(int,fields[:4]));assert k not in seen;seen.add(k);x,m=lookup.pop(k);assert fields[4]==m['status'],(k,fields[4],m['status']);assert list(map(int,fields[5].split(',')))==x['exact_template_rows_by_phase'],(k,fields[5],x['exact_template_rows_by_phase']);counts+=5
 if m['status']=='CONDITIONAL_JOINT_FIT_RETURNED':
  actual=np.array(list(map(float,fields[6].split(','))));expected=np.array(m['phase_depth']+m['conditional_error']+m['primary_minus_control_depth']+m['difference_conditional_error']);assert len(actual)==18;assert np.allclose(actual,expected,rtol=2e-6,atol=2e-10),(k,actual,expected);dif=np.abs(actual-expected);maxerr=np.maximum(maxerr,[max(dif[:5]),max(dif[5:10]),max(dif[10:14]),max(dif[14:])]);finite+=1
assert not lookup and len(seen)==81 and finite==69
out={'scope':'ACTUAL_ORIGINAL_KOTLIN_PROFILE_AND_NORMAL_SOLVER_GROUPED_REFERENCE_PARITY_NOT_FAP','requested':len(seen),'finite':finite,'unestimable':81-finite,'template_row_counts_matched':counts,'numeric_values_matched':finite*18,'max_absolute_error':dict(zip(['depth','conditional_error','contrast','contrast_error'],maxerr.tolist())),'input_sha256':H((p/'GROUPED_KOTLIN_INPUT.bin').read_bytes()),'kotlin_raw_sha256':H(raw),'python_result_sha256':H(jraw),'no_protected_access':True,'FAP':None}
assert out['input_sha256']=='56580995c5f81b098c293cb0741110737ee7df25e40b0a19f1eb37d1c78231f1';print(json.dumps(out,indent=2,sort_keys=True))
