import json,hashlib,sys,numpy as np
from pathlib import Path
p=Path(sys.argv[1])/'terminal-joint-companions';H=lambda b:hashlib.sha256(b).hexdigest()
raw=(p/'RESULT.json').read_bytes();assert H(raw)=='54a4abf4a7842e41be13854a75f00068448917708d6c5b745df6a326891631c4';r=json.loads(raw);k=(p/'KOTLIN.tsv').read_bytes()
seen=set();count=0;counts=0;maximum=0.;predict_error=0.
for line in k.decode().splitlines():
 f=line.split('\t');i,mi,n=map(int,f[:3]);assert (i,mi) not in seen;seen.add((i,mi))
 c=r['cases'][i];m=c['models'][mi];assert c['case_ordinal']==i and m['covariance_model']==mi and n==m['used_rows'];assert list(map(int,f[3].split(',')))==c['template_rows'];counts+=len(c['template_rows'])
 a=np.array(list(map(float,f[4].split(','))))
 b=m['coefficients']+m['conditional_errors']+m['primary_minus_control_depth']+m['primary_minus_control_error']
 if c['omitted_original_control']:
  v=m['omitted_control_prediction'];b.extend([v['TCE2_profile_integral'],v['TCE3_profile_integral'],v['both_predicted_sum'],v['conditional_amplitude_prediction_error']])
  predict_error=max(predict_error,float(np.max(abs(a[-4:]-np.array(b[-4:])))))
 b=np.array(b);assert len(a)==len(b) and np.allclose(a,b,rtol=2e-6,atol=2e-10),(i,mi,a,b)
 maximum=max(maximum,float(np.max(abs(a-b))));count+=len(a)
assert seen=={(i,j)for i in range(13) for j in range(3)} and len(seen)==39
print(json.dumps({'scope':'ORIGINAL_KOTLIN_SOLVER_VS_INDEPENDENT_QR_JOINT_COMPANION_B','fits':39,'numeric_values':count,'template_counts':counts,'max_abs_error':maximum,'max_abs_prediction_error':predict_error,'python_sha256':H(raw),'kotlin_sha256':H(k),'FAP':None,'FPP':None,'NFPP':None},sort_keys=True,indent=2))
