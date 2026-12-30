import hashlib,itertools,json,pathlib
p=pathlib.Path('.')
h=hashlib.sha256();cases=checks=0
for n,m in [(4,2),(3,3)]:
 for k in range(3**(n*m)):
  v=k;a=[]
  for i in range(n):
   row=[]
   for j in range(m):row.append(v%3-1);v//=3
   a.append(row)
  r=[min(sum(b[j]>=a[i][j]for b in a)for j in range(m))for i in range(n)]
  z=[sum(u<=x for u in r)for x in r]
  for c in range(n+1):assert sum(v<=c for v in z)<=c;checks+=1
  line=f'{n},{m},{k}:'+','.join(map(str,r))+':'+','.join(map(str,z))+'\n';h.update(line.encode());cases+=1
expected=dict(x.split('=',1)for x in (p/'KOTLIN.tsv').read_text().splitlines());assert expected=={'matrices':str(cases),'rank_checks':str(checks),'invalid_rejected':'5','sha256':h.hexdigest()}
print(json.dumps({'exhaustive_matrices':cases,'conditional_rank_inequality_checks':checks,'invalid_inputs_rejected_in_Kotlin':5,'digest':h.hexdigest(),'python_brute_force_parity':True,'scientific_exchangeability_demonstrated':False,'actual_Hunter_terminal_FAP':None,'FPP':None,'NFPP':None,'production_changed':False,'protected_data_accessed':False},indent=2,sort_keys=True))
