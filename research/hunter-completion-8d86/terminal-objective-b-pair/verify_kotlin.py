import hashlib,json,numpy as np,sys
from pathlib import Path
p=Path(sys.argv[1])/'terminal-objective-b-pair';H=lambda b:hashlib.sha256(b).hexdigest()
raw=(p/'RESULT.json').read_bytes();assert H(raw)=='4473979d33df1d8f337071069031ee6341cfddba2a66b120e1afb57f8e15e794';j=json.loads(raw);k=(p/'KOTLIN.tsv').read_bytes();seen=set();err=np.zeros(4)
for line in k.decode().splitlines():
 f=line.split('\t');di,lane,rank,model=map(int,f[:4]);assert lane==0 and (di,rank) in [(1,9),(2,7)] and (di,model) not in seen;seen.add((di,model))
 x=j['rows'][di-1]['new_models'][model];assert f[4]==x['status']=='CONDITIONAL_JOINT_FIT_RETURNED' and list(map(int,f[5].split(',')))==x['template_rows']
 a=np.array(list(map(float,f[6].split(','))));e=np.array(x['phase_depth']+x['conditional_error']+x['primary_minus_control_depth']+x['difference_conditional_error'])
 assert np.allclose(a,e,rtol=2e-6,atol=2e-10)
 d=np.abs(a-e);err=np.maximum(err,[max(d[:5]),max(d[5:10]),max(d[10:14]),max(d[14:])])
assert seen=={(i,j)for i in [1,2]for j in range(3)}
print(json.dumps({'scope':'ORIGINAL_KOTLIN_FIXED_B_PAIR_NUMERICAL_PARITY_NOT_CALIBRATION','fits':6,'numeric_values':108,'template_counts':30,'max_errors':dict(zip(['depth','conditional_error','contrast','contrast_error'],err.tolist())),'python_sha256':H(raw),'kotlin_sha256':H(k),'FAP':None,'FPP':None,'NFPP':None},sort_keys=True,indent=2))
