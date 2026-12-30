import ast,hashlib,json,pathlib,struct,math,numpy as np
P=pathlib.Path(__file__).parent;R=P.parent;H=lambda b:hashlib.sha256(b).hexdigest()
pins={'terminal-joint-stack-reconstruction/LOCAL_EXPECTED.json':'b72bba1d487b00ea880299ee7049032c7a4c2c18dc66ee092583160feabf2dff','terminal-joint-stack-reconstruction/KOTLIN.jsonl':'ac740e76ada803c861a2b0005140d5be7bf7cb863154cad9dba369fa75548b10','terminal-joint-catalog-condition/KNOWN.tsv':'d3a77634d06ebe66ec3078c63a43f333188bc1ecc90101033c612ef5197332b1','terminal-pooled-gls-reconstruction/LOCAL_INPUT.bin':'86e2c357d810358196e59bb619792246dafbdb582d91bce73817fcc4889c6ceb','audit_grouped_b_covariance.py':'f5ef24ca58875f3e3f0d0629941de093166185320b29c9a89c03e1556c24c4cd'}
def read(f):b=(R/f).read_bytes();assert H(b)==pins[f];return b
r=json.loads(read('terminal-joint-stack-reconstruction/LOCAL_EXPECTED.json'));kt=[json.loads(l)for l in read('terminal-joint-stack-reconstruction/KOTLIN.jsonl').splitlines()];raw=read('terminal-pooled-gls-reconstruction/LOCAL_INPUT.bin');pos=0;n,=struct.unpack_from('>i',raw,pos);pos+=4;assert n==2;data={}
for _ in range(n):
 di,=struct.unpack_from('>i',raw,pos);pos+=4
 for j in range(2):
  side,n,=struct.unpack_from('>ci',raw,pos);pos+=5;data[di,side.decode()]=np.frombuffer(raw,'>f8',count=3*n,offset=pos).reshape(n,3).astype(float).T;pos+=3*n*8
m,=struct.unpack_from(">i",raw,pos);pos+=4;assert m==6 and pos+32*m==len(raw)
known=[]
for l in read('terminal-joint-catalog-condition/KNOWN.tsv').decode().splitlines():
 g,i,p,t,d=l.split()
 if g=='4':known.append((float(p),float(t),float(d)))
assert len(known)==3
buf=bytearray(struct.pack('>i',len(kt)));meta=[]
for c,k in zip(r['cases'],kt,strict=True):
 ix=c['clock_index'];assert k['clock_index']==ix;di=c['dataset'];t,y,e=data[di,'B'];clocks=[tuple(c['clock'])]+(known if di==1 else []);keep=np.ones(len(t),dtype=bool)
 for p,ep,h in clocks:
  keep &= abs((t-ep)-np.rint((t-ep)/p)*p)>(h/24+120/86400)/2
 t,y,e=t[keep],y[keep],e[keep];amp,tau,jitter=[k['stack'][n]for n in ('A_noiseAmplitudePpm','A_noiseCorrelationDays','A_noiseJitterPpm')];amp*=1e-6;jitter*=1e-6
 buf+=struct.pack('>iiddd',ix,len(t),amp,tau,jitter)+np.column_stack([t,y,e]).astype('>f8').tobytes()
 meta.append(dict(case=ix,dataset=di,B_sector=c['B_sector'],rows=len(t),excluded_primary_and_catalogue=len(keep)-int(keep.sum()),A_noiseAmplitudePpm=amp*1e6,A_noiseCorrelationDays=tau,A_noiseJitterPpm=jitter*1e6))
(P/'INPUT.bin').write_bytes(buf);(P/'RECEIPT.json').write_text(json.dumps(dict(pins=pins,input_sha256=H(buf),cases=meta),indent=2,sort_keys=True)+'\n')
