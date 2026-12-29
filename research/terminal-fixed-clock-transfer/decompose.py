from pathlib import Path
import math,json,hashlib
p=Path(__file__).parent;raw=(p/'RESULT.json').read_bytes();r=json.loads(raw);q={(x['section'],x['model'],x['a'],x['b']):x for x in r['rows']};out=[]
for _,j,a,b in sorted(k for k in q if k[0]=='A'):
 x=q['A',j,a,b];y=q['B',j,a,b]
 for direction in ('a_to_b','b_to_a'):
  if direction=='a_to_b':source='beta_a';target='beta_b';tr='a_to_b_transfer';res='b_residual_after_a_projection'
  else:source='beta_b';target='beta_a';tr='b_to_a_transfer';res='a_residual_after_b_projection'
  parts=[(y[tr]-x[tr])*x[source],y[tr]*(y[source]-x[source]),y[res]-x[res]];delta=y[target]-x[target];assert math.isclose(sum(parts),delta,abs_tol=1e-14)
  out.append({'model':j,'a':a,'b':b,'direction':direction,'target_depth_B_minus_A_ppm':delta*1e6,'fixed_geometry_transfer_change_ppm':parts[0]*1e6,'reference_depth_change_ppm':parts[1]*1e6,'residual_change_ppm':parts[2]*1e6})
print(json.dumps({'scope':'ALGEBRAIC_DECOMPOSITION_NOT_CAUSAL_IDENTIFICATION','input_sha256':hashlib.sha256(raw).hexdigest(),'rows':out,'FAP':None,'protected_access':False},indent=2,sort_keys=True))
