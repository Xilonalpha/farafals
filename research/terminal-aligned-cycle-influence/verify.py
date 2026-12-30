import json,pathlib,math
P=pathlib.Path(__file__).parent
a=json.loads((P/'LOCAL_EXPECTED.json').read_text());b=[r.split('\t')for r in (P/'KOTLIN.tsv').read_text().splitlines()];assert len(a)==len(b)==95 and (P/'KOTLIN.tsv').read_bytes()==(P/'KOTLIN.verify.tsv').read_bytes()
m=0.;n=0
for x,y in zip(a,b,strict=True):
 for i,(v,s)in enumerate(zip(x,y,strict=True)):
  if i in (0,3,4):assert v==int(s)
  elif v is None:assert s=='null'
  else:d=abs(v-float(s));assert d<1e-10; m=max(m,d);n+=1
print(json.dumps(dict(routes=len(a),numeric_comparisons=n,max_abs_margin_error=m,kotlin_repeat_exact=True),sort_keys=True,indent=2))
