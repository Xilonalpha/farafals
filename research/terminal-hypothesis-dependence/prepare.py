from pathlib import Path
import hashlib,json,struct
H=lambda b:hashlib.sha256(b).hexdigest();p=Path(__file__).parent;base=p.parent;plan=json.loads((p/'PLAN.json').read_bytes());pins=plan['pins']
def read(f,h):
 b=f.read_bytes();assert H(b)==h;return b
mapping=json.loads(read(base/'terminal-common-a-surface/INPUT_RECEIPT.json',pins['A_mapping']));keys={x['geometry']:(x['dataset'],bytes.fromhex(''.join(x['clock']))) for x in mapping['route_mapping']};assert len(keys)==98
buf=bytearray(b'GRA1'+struct.pack('>i',6));meta=[]
for sec,dir in [('A','terminal-common-a-surface'),('B','terminal-common-b-surface')]:
 raw=read(base/dir/'INPUT.bin',pins[sec+'_input']);assert raw[:4]==b'GBK1' and struct.unpack_from('>i',raw,4)[0]==3
 i=8;ds={}
 for _ in range(3):
  d,n=struct.unpack_from('>ii',raw,i);i+=8;out=bytearray()
  for j in range(n):
   t,y,e,k=struct.unpack_from('>dddi',raw,i);i+=28
   out+=struct.pack('>ddi',t,e,k)+raw[i:i+8*k];i+=8*k
  ds[d]=(n,out)
 m,=struct.unpack_from('>i',raw,i);i+=4;assert m==98;spec={}
 for _ in range(m):
  di,gid,rank=struct.unpack_from('>iii',raw,i);i+=12;spec[gid]=(di,raw[i:i+24]);i+=24
 assert i==len(raw) and keys==spec
 for d,(n,rows) in sorted(ds.items()):
  id=len(meta)+1;buf+=struct.pack('>ii',id,n)+rows
  v=[(gid,bits) for gid,(dd,bits) in sorted(spec.items()) if dd==d];buf+=struct.pack('>i',len(v))
  for gid,bits in v:buf+=struct.pack('>i',gid)+bits
  meta.append({'id':id,'section':sec,'dataset':d,'rows':n,'geometries':len(v)})
assert len(meta)==6
(p/'INPUT.bin').write_bytes(buf);out={'input_sha256':H(buf),'datasets':meta,'A_flux_in_input':False,'B_flux_in_input':False}
(p/'INPUT_RECEIPT.json').write_text(json.dumps(out,indent=2,sort_keys=True)+'\n');print(out)
