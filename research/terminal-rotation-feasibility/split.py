import hashlib,json,pathlib,struct,math,numpy as np
P=pathlib.Path(__file__).parent;R=P.parent;H=lambda b:hashlib.sha256(b).hexdigest()
raw=(R/'terminal-pooled-gls-reconstruction/LOCAL_INPUT.bin').read_bytes();assert H(raw)=='86e2c357d810358196e59bb619792246dafbdb582d91bce73817fcc4889c6ceb'
pos=4;bound={}
for _ in range(2):
 di,=struct.unpack_from('>i',raw,pos);pos+=4
 for j in range(2):
  side,n=struct.unpack_from('>ci',raw,pos);pos+=5;t=np.frombuffer(raw,'>f8',count=3*n,offset=pos).reshape(n,3)[:,0].astype(float);pos+=24*n
  if side==b'B':
   ix=int(np.argmax(np.diff(t)));bound[di]=(float((t[ix]+t[ix+1])/2),float(t[ix+1]-t[ix]))
r=json.loads((P/'RECEIPT.json').read_bytes());raw=(P/'INPUT.bin').read_bytes();assert H(raw)==r['input_sha256'];pos=4;buf=bytearray(struct.pack('>i',10));meta=[]
for c in r['cases']:
 ix,n,amp,tau,jitter=struct.unpack_from('>iiddd',raw,pos);pos+=32;assert ix==c['case'];rows=np.frombuffer(raw,'>f8',count=3*n,offset=pos).reshape(n,3);pos+=24*n
 cut,gap=bound[c['dataset']];omitted=math.exp(-gap/tau)
 for si,mask in enumerate((rows[:,0]<cut,rows[:,0]>=cut)):
  a=rows[mask];i=ix*2+si;assert len(a)>10
  buf+=struct.pack('>iiddd',i,len(a),amp,tau,jitter)+a.astype('>f8').tobytes()
  meta.append(dict(c,case=i,original_case=ix,segment=si,rows=len(a),boundary_btjd=cut,original_gap_days=gap,cross_gap_ou_factor=omitted))
assert pos==len(raw) and len(meta)==10
(P/'SEGMENT_INPUT.bin').write_bytes(buf);(P/'SEGMENT_RECEIPT.json').write_text(json.dumps(dict(pins=r['pins'],input_sha256=H(buf),cases=meta),indent=2,sort_keys=True)+'\n')
