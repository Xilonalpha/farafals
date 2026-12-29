"""Reconstruct the archived actual residual transition, not a calibration experiment."""
import json,struct,hashlib,sys
from pathlib import Path
src,old,new=sys.argv[1:];raw=Path(src).read_bytes();off=4;assert raw[:4]==b'RMC1'
H=lambda b:hashlib.sha256(b).hexdigest()
def get(fmt):
 global off
 a=struct.unpack_from('>'+fmt,raw,off);off+=struct.calcsize('>'+fmt);return a
sets=[]
for _ in range(2):
 n,=get('i');sets.append([get('ddd') for i in range(n)])
tic,p,t,h=get('qddd');assert off==len(raw)
x=json.loads(Path(old).read_bytes());e=json.loads(Path(new).read_bytes())
assert x['tic']==tic and e['pass']==e['maskCount']==1
def bits(v):return str(struct.unpack('>q',struct.pack('>d',v))[0])
def cadence(xx):
 d=b'HUNTER_CADENCE_IDENTITY_ORDER_V1'
 b=struct.pack('>H',len(d))+d+struct.pack('>i?',len(xx),False)
 return H(b+b''.join(struct.pack('>d',r[0]) for r in xx))
def canonical(v):
 def i(x):return struct.pack('>i',x)
 def text(x):x=x.encode();return i(len(x))+x
 if v is None:return b'\x00'
 if isinstance(v,dict):return b'\x01'+i(len(v))+b''.join(text(k)+canonical(v[k]) for k in sorted(v))
 if isinstance(v,list):return b'\x02'+i(len(v))+b''.join(map(canonical,v))
 if isinstance(v,bool):return b'\x04'+struct.pack('>?',v)
 if isinstance(v,int):return b'\x03'+text(str(v))
 if isinstance(v,str):return b'\x05'+text(v)
 raise AssertionError(v)
mask={'tic':tic,'periodBits':bits(p),'epochBits':bits(t),'durationHoursBits':bits(h)}
assert e['maskSequence']==[mask] and e['maskSequenceSha256']==H(canonical([mask])) and e['previousMaskSequenceSha256']==H(canonical([]))
summary=[]
for side,rows in zip(('A','B'),sets):
 nxt=[];matched=0;digest=hashlib.sha256()
 for i,r in enumerate(rows):
  dt=r[0]-t
  first=0 if abs(dt-round(dt/p)*p)<=min(h/24,p/8) else -1
  digest.update(struct.pack('>iid',i,first,r[0]))
  if first<0:nxt.append(r)
  else:matched+=1
 op=e[side]
 assert op['scope']=='ACTUAL_CUMULATIVE_MASK_MEMBERSHIP_NOT_FAP' and op['calibrationEligible'] is False
 assert op['originalRows']==op['previousRows']==len(rows) and op['remainingRows']==len(nxt)
 assert op['firstMatchCounts']==[matched] and op['membershipSha256']==digest.hexdigest()
 assert op['originalCadenceOrderSha256']==op['previousCadenceOrderSha256']==cadence(rows)
 assert op['remainingCadenceOrderSha256']==cadence(nxt)
 assert op['firstRemainingBtjdBits']==bits(nxt[0][0]) and op['lastRemainingBtjdBits']==bits(nxt[-1][0])
 assert op['remainingSpanDaysBits']==bits(nxt[-1][0]-nxt[0][0])
 assert len(nxt)>=200 and len(nxt)>=.65*len(rows) and len(nxt)<len(rows) and nxt[-1][0]-nxt[0][0]>3 and len(rows)-len(nxt)>=2 and op['gate']=='WITHIN'
 prefix='Discovery' if side=='A' else 'Validation'
 for g in x['completedGrids']:
  sc=g['gridExecutionScope'];pno=g['pass']
  assert pno in (1,2)
  assert sc['residual'+prefix+'CadenceOrderSha256']==cadence(rows if pno==1 else nxt)
  assert sc['residual'+prefix+'Cadences']==len(rows if pno==1 else nxt)
  assert sc['appliedMaskSequenceSha256']==e['previousMaskSequenceSha256' if pno==1 else 'maskSequenceSha256']
 summary.append({'side':side,'original':len(rows),'removed':matched,'remaining':len(nxt),'membershipSha256':digest.hexdigest(),
  'previousCadenceOrderSha256':cadence(rows),'remainingCadenceOrderSha256':cadence(nxt),'historicalGridBindingsExact':True})
print(json.dumps({'scope':'ACTUAL_ARCHIVED_RESIDUAL_TRANSITION_RECONSTRUCTED_NOT_FAP','inputSha256':H(raw),
 'oldReceiptSha256':H(Path(old).read_bytes()),'newEvidenceSha256':H(Path(new).read_bytes()),'groups':summary,
 'protectedAccess':False,'newPhotometry':0,'calibrationEligible':False},sort_keys=True))
