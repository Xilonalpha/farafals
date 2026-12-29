from pathlib import Path
import numpy as np
import hashlib,json,struct,ast
H=lambda b:hashlib.sha256(b).hexdigest();p=Path(__file__).parent;base=p.parent;plan=json.loads((p/'PLAN.json').read_bytes());pins=plan['pins']
def read(f,h):
 b=f.read_bytes();assert H(b)==h;return b
source=read(base/'upstream_physical.py','f32e16d92e6da3e06604fe40088443d97c12f6875a80104f1f50f6b7d484943c');funcs=[x for x in ast.parse(source).body if isinstance(x,ast.FunctionDef) and x.name in ('prepared','identity')];assert len(funcs)==2;exec(compile(ast.Module(body=funcs,type_ignores=[]),'identity','exec'))
a=json.loads(read(base/'terminal-common-a-surface/INPUT_RECEIPT.json',pins['A_route_mapping']))
prior=json.loads(read(base/'terminal-direct-gate-capture/PREPARED.json',pins['B_direct_prepared']))
g=read(base/'GROUPED_KOTLIN_INPUT.bin',pins['B_grouped_input']);raw=read(base/'terminal-direct-gate-capture/ACTUAL_DIRECT.bin',pins['B_direct_input']);assert raw[:4]==b'DGC1' and struct.unpack_from('>i',raw,4)[0]==4
i=8;data={}
for _ in range(4):
 tic,pn,n=struct.unpack_from('>qii',raw,i);i+=16;r=np.frombuffer(raw,'>f8',count=n*5,offset=i).reshape(n,5).astype(float);i+=40*n;data[tic,pn]=r[:,:3].copy()
assert g[:4]==b'GBK1' and struct.unpack_from('>i',g,4)[0]==2
i=8;pieces={};meta=[]
for _ in range(2):
 pn,n=struct.unpack_from('>ii',g,i);i+=8;start=i;rows=[]
 for j in range(n):
  t,y,e,k=struct.unpack_from('>dddi',g,i);i+=28+8*k;rows.append((t,y,e))
 old=data[231717326,pn];assert np.array_equal(old,np.asarray(rows))
 di=pn+1;pieces[di]=struct.pack('>ii',di,n)+g[start:i];meta.append((231717326,pn,di,n,identity(tuple(old.T))))
r=data[259377017,1];b=bytearray(struct.pack('>ii',4,len(r)))
for t,y,e in r:b+=struct.pack('>dddid',t,y,e,1,t)
pieces[4]=b;meta.append((259377017,1,4,len(r),identity(tuple(r.T))))
for tic,pn,di,n,h in meta:
 q={v['B_prepared_sha256'] for v in prior['routes'] if (v['tic'],v['pass'])==(tic,pn)};assert q=={h}
join=json.loads(read(base/'terminal-observed-route-join/RESULT.json',pins['actual_gate_join']));by={r['ordinal']:r for r in join['rows']};assert len(by)==len(a['route_mapping'])==99
idx={(tic,pn):di for tic,pn,di,n,h in meta};spec={}
for r in a['route_mapping']:
 v=by[r['ordinal']];assert r['clock']==v['clock'] and idx[v['tic'],v['pass']]==r['dataset'];key=r['geometry'];val=(r['dataset'],bytes.fromhex(''.join(r['clock'])))
 if key in spec:assert spec[key]==val
 else:spec[key]=val
assert len(spec)==98;b=bytearray(b'GBK1'+struct.pack('>i',3))
for di in (2,3,4):b+=pieces[di]
b+=struct.pack('>i',len(spec))
for gid,(di,bits) in spec.items():b+=struct.pack('>iii',di,gid,1)+bits
(p/'INPUT.bin').write_bytes(b);out={'input_sha256':H(b),'unique_geometries':98,'route_count':99,'B_rows':[{'tic':t,'pass':pn,'dataset':d,'rows':n,'prepared_sha256':h} for t,pn,d,n,h in meta],'route_mapping':a['route_mapping']};(p/'INPUT_RECEIPT.json').write_text(json.dumps(out,sort_keys=True,indent=2)+'\n');print({k:v for k,v in out.items() if k!='route_mapping'})
