from pathlib import Path
import hashlib,json,struct
import numpy as np
p=Path(__file__).parent;base=p.parent;H=lambda b:hashlib.sha256(b).hexdigest();plan=json.loads((p/'PLAN.json').read_bytes());pins=plan['pins']
def read(f,h):
 b=f.read_bytes();assert H(b)==h;return b
raw=read(base/'terminal-fixed-clock-transfer/INPUT.bin',pins['transfer_input']);rec=json.loads(read(base/'terminal-fixed-clock-transfer/INPUT_RECEIPT.json',pins['transfer_receipt']));aa=json.loads(read(base/'terminal-common-a-surface/RESULT.json',pins['common_A']));prior={(r['ordinal'],r['model']):r['A'] for r in aa['rows']}
assert raw[:4]==b'CT1A' and struct.unpack_from('>i',raw,4)[0]==4;i=8;A={};B={}
for _ in range(4):
 di,n=struct.unpack_from('>ii',raw,i);i+=8;start=i;rows=[];native=[]
 for j in range(n):
  t,y,e,k=struct.unpack_from('>dddi',raw,i);i+=28
  native.append(np.frombuffer(raw,'>f8',count=k,offset=i).astype(float));i+=8*k;rows.append((t,e))
 rawrows=raw[start:i];m,=struct.unpack_from('>i',raw,i);i+=4;assert m==3;clocks=[]
 for j in range(m):
  oid,per,e,h=struct.unpack_from('>iddd',raw,i);i+=28;clocks.append((oid,per,e,h))
 meta=rec['datasets'][di-1];assert meta['data_id']==di and meta['ordinals']==[x[0] for x in clocks]
 key=meta['dataset']
 if meta['section']=='A':A[key]=(rows,native,clocks)
 else:B[key]=(np.concatenate(native),clocks) # B flux and errors not serialized or used
assert i==len(raw) and set(A)==set(B)=={2,4}
out=bytearray(b'FIS1'+struct.pack('>i',2));metadata=[]
for key,(rows,native,clocks) in sorted(A.items()):
 bb,bc=B[key];assert clocks==bc
 out+=struct.pack('>ii',key,len(rows))
 for (t,e),g in zip(rows,native):out+=struct.pack('>ddi',t,e,len(g))+g.astype('>f8').tobytes()
 out+=struct.pack('>i',len(bb))+bb.astype('>f8').tobytes()
 out+=struct.pack('>i',3)
 for oid,per,e,h in clocks:
  depths=[prior[oid,j]['depth'] for j in range(3)];assert all(x>0 for x in depths)
  out+=struct.pack('>idddddd',oid,per,e,h,*depths)
 metadata.append({'dataset':key,'A_groups':len(rows),'B_native_timestamps':len(bb),'clocks':[x[0] for x in clocks]})
(p/'INPUT.bin').write_bytes(out);(p/'INPUT_RECEIPT.json').write_text(json.dumps({'input_sha256':H(out),'datasets':metadata,'B_flux_in_input':False,'B_uncertainties_in_input':False},sort_keys=True,indent=2)+'\n');print(H(out),metadata)
