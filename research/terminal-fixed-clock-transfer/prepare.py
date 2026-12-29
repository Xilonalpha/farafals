from pathlib import Path
import json,struct,hashlib
p=Path(__file__).parent;base=p.parent;H=lambda b:hashlib.sha256(b).hexdigest();plan=json.loads((p/'PLAN.json').read_bytes());pins=plan['pins']
def read(f,h):
 b=f.read_bytes();assert H(b)==h;return b
mapping=json.loads(read(base/'terminal-common-a-surface/INPUT_RECEIPT.json',pins['A_mapping']));mp={x['ordinal']:x for x in mapping['route_mapping']};groups=list(plan['pairs'].values());ids={x for g in groups for x in g};assert len(ids)==6
buf=bytearray(b'CT1A'+struct.pack('>i',4));meta=[]
for label,dir in [('A','terminal-common-a-surface'),('B','terminal-common-b-surface')]:
 raw=read(base/dir/'INPUT.bin',pins[label+'_input']);assert raw[:4]==b'GBK1' and struct.unpack_from('>i',raw,4)[0]==3
 i=8;ds={}
 for _ in range(3):
  d,n=struct.unpack_from('>ii',raw,i);i+=8;start=i
  for j in range(n):
   *_,k=struct.unpack_from('>dddi',raw,i);i+=28+8*k
  ds[d]=(n,raw[start:i])
 m,=struct.unpack_from('>i',raw,i);i+=4;assert m==98;spec={}
 for _ in range(m):
  di,gid,rank=struct.unpack_from('>iii',raw,i);i+=12;spec[gid]=(di,raw[i:i+24]);i+=24
 assert i==len(raw)
 for g in groups:
  d=mp[g[0]]['dataset'];n,rows=ds[d];assert all(mp[x]['dataset']==d for x in g)
  data_id=len(meta)+1;buf+=struct.pack('>ii',data_id,n)+rows
  buf+=struct.pack('>i',len(g))
  for ordinal in g:
   r=mp[ordinal];di,clock=spec[r['geometry']];assert di==d and clock==bytes.fromhex(''.join(r['clock']));buf+=struct.pack('>i',ordinal)+clock
  meta.append({'data_id':data_id,'section':label,'dataset':d,'rows':n,'ordinals':g})
assert len(meta)==4
(p/'INPUT.bin').write_bytes(buf);out={'input_sha256':H(buf),'datasets':meta};(p/'INPUT_RECEIPT.json').write_text(json.dumps(out,indent=2,sort_keys=True)+'\n');print(out)
