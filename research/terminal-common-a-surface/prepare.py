from pathlib import Path
import hashlib,json,struct
H=lambda b:hashlib.sha256(b).hexdigest();p=Path(__file__).parent;base=p.parent;plan=json.loads((p/'PLAN.json').read_bytes())
def read(f,h):
 b=f.read_bytes();assert H(b)==h;return b
raw=read(base/'terminal-same-period-a-geometry/A_INPUT.bin',plan['inputs']['A_grouped_input'])
meta=json.loads(read(base/'terminal-same-period-a-geometry/A_PREPARED.json',plan['inputs']['A_prepared_receipt']))
join=json.loads(read(base/'terminal-observed-route-join/RESULT.json',plan['inputs']['actual_gate_join']))
obs=json.loads(read(base/'OBSERVED_TERMINAL_VECTOR.json',plan['inputs']['prior_terminal_vector']))
assert len(join['rows'])==99 and raw[:4]==b'GBK1' and struct.unpack_from('>i',raw,4)[0]==4
i=8;pieces={}
for _ in range(4):
 start=i;di,n=struct.unpack_from('>ii',raw,i);i+=8
 for j in range(n):
  t,y,e,k=struct.unpack_from('>dddi',raw,i);i+=28+8*k
 pieces[di]=raw[start:i]
assert struct.unpack_from('>i',raw,i)[0]==7
index={(r['tic'],r['pass']):r['dataset'] for r in meta['datasets']}
spec={};route=[]
for r in join['rows']:
 old=obs['rows'][r['ordinal']];assert old['clock_binary64']==r['clock'] and (old['tic'],old['pass'])==(r['tic'],r['pass'])
 di=index[r['tic'],r['pass']];bits=bytes.fromhex(''.join(r['clock']));assert len(bits)==24
 key=di,bits
 if key not in spec:spec[key]=len(spec)+1
 route.append({'ordinal':r['ordinal'],'dataset':di,'geometry':spec[key],'clock':r['clock']})
buf=bytearray(b'GBK1'+struct.pack('>i',3))
for di in [2,3,4]:buf+=pieces[di]
buf+=struct.pack('>i',len(spec))
for (di,bits),gid in spec.items():buf+=struct.pack('>iii',di,gid,1)+bits
(p/'INPUT.bin').write_bytes(buf);out={'input_sha256':H(buf),'unique_geometries':len(spec),'route_count':len(route),'route_mapping':route}
(p/'INPUT_RECEIPT.json').write_text(json.dumps(out,sort_keys=True,indent=2)+'\n');print({k:v for k,v in out.items() if k!='route_mapping'})
