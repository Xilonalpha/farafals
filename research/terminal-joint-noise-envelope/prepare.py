import json,pathlib,hashlib,decimal,sys
D=decimal.Decimal;p=pathlib.Path(__file__).parent;pl=json.loads((p/'PLAN.json').read_bytes())
def read(n,h):
 b=(p.parent/n/'RESULT.json').read_bytes();assert hashlib.sha256(b).hexdigest()==h
 return json.loads(b,parse_float=D)['rows']
a=read('terminal-common-a-surface',pl['source_A_sha256']);r=read('terminal-common-b-surface',pl['source_AB_sha256'])
assert len(a)==len(r)==297
key=lambda x:(x['tic'],x['pass'],x['lane'],x['rank'],x['ordinal'],x['geometry'],x['model'])
aa={key(x):x for x in a};assert len(aa)==len(r)
seen={};lines=[]
for i,x in enumerate(r):
 z=aa[key(x)];assert x['A']==z['A'] and x['actual_repeat_and_morphology_pass']==z['actual_repeat_and_morphology_pass']
 y=x['B_primary_only'];u=x['A'];assert y['status']==u['status']=='RETURNED' and u['error']>0 and y['error']>0
 k=tuple((x['tic'],x['pass'],x['geometry'],x['model']));v=(u['depth'],u['error'],y['depth'],y['error'])
 if k in seen:assert seen[k]==v
 first=k not in seen;seen[k]=v
 lines.append('\t'.join(map(str,(i,x['model'],int(first),int(x['actual_repeat_and_morphology_pass']),*v))))
assert len(seen)==294
print('\n'.join(lines))
