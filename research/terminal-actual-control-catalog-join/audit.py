import json,gzip,struct,hashlib,collections as C,math,pathlib
P=pathlib.Path(__file__).parent;R=P.parent;H=lambda b:hashlib.sha256(b).hexdigest();plan=json.loads((P/'PLAN.json').read_text())
def load(name):
 b=(R/name).read_bytes();assert H(b)==plan['pins'][name],name;return b
raw=json.loads(gzip.decompress(load('terminal-raw-phase-preimages/LOCAL_PHASE_PREIMAGES.json.gz')));meta=json.loads(load('terminal-common-b-surface/INPUT_RECEIPT.json'));join=json.loads(load('terminal-observed-route-join/RESULT.json'));data=load('terminal-common-b-surface/INPUT.bin');assert H(data)==meta['input_sha256'];assert data[:4]==b'GBK1';index={r['dataset']:(r['tic'],r['pass'])for r in meta['B_rows']};assert len(index)==3
# Read exact clocks from the binary used by the prior conditional fits, not rounded floating values.
i=8
for _ in range(3):
 di,n=struct.unpack_from('>ii',data,i);i+=8;assert next(r['rows']for r in meta['B_rows']if r['dataset']==di)==n
 for j in range(n):k=struct.unpack_from('>i',data,i+24)[0];i+=28+8*k
n,=struct.unpack_from('>i',data,i);i+=4;assert n==98
clock={}
for _ in range(n):
 di,gid,rank=struct.unpack_from('>iii',data,i);bits=tuple(data[i+12+j*8:i+20+j*8].hex()for j in range(3));i+=36;key=(*index[di],bits);assert key not in clock;clock[key]=(di,gid)
assert i==len(data)
by={x['ordinal']:x for x in join['rows']};assert len(by)==99
for r in meta['route_mapping']:
 j=by[r['ordinal']];assert tuple(j['clock'])==tuple(r['clock']) and clock[j['tic'],j['pass'],tuple(j['clock'])]==(r['dataset'],r['geometry'])
# Parse both already numerically verified Kotlin reference fit tables.
def models(name):
 out={}
 for s in load(name).decode().splitlines():
  di,gid,model,phase,count,*v=s.split('\t');k=(int(di),int(gid),int(model),int(float(phase)*100));assert k not in out;out[k]=(int(count),None if v==['UNAVAILABLE']else tuple(map(float,v)))
 assert len(out)==882;return out
old=models('terminal-joint-control-phase/b.joint.tsv');new=models('terminal-joint-catalog-condition/b.estimable.tsv');assert set(old)==set(new)
for k in old:assert old[k][0]==new[k][0] and (old[k][1]is None)==(new[k][1]is None)
# Deduplicate exact clocks only when observed hit label agrees. Retain all actual receipts separately.
phases=C.defaultdict(list);route_count=C.Counter();cnt=C.Counter();gcount=C.defaultdict(C.Counter);rows=[]
for r in raw:
 if r['side']!='B':continue
 key=r['tic'],r['pass'],tuple(r['clock_bits'][:3]);assert key in clock;di,gid=clock[key];q=r['phase'];route_count[r['receipt_sha256']]+=1
 if q['percent']==0:continue
 b=bytes.fromhex(r['raw_hex']);hit=None
 if b:
  assert H(b)==q['operandsSha256'];hit=q['gateSupported']>0;assert hit==any(e[-1]for e in struct.iter_unpack('>iqii7d?',b))
 else:assert q['status']=='UNAVAILABLE_NO_GATE_OPERANDS'
 phases[di,gid,q['percent']].append(hit);cnt['receipt_control_phases']+=1
assert len(route_count)==100 and set(route_count.values())=={4} and len(phases)==294
for (di,gid,ph),hits in sorted(phases.items()):
 category='CONFLICT' if len(set(hits))!=1 else 'UNAVAILABLE_GATE' if hits[0]is None else 'HIT' if hits[0]else 'NO_HIT';cnt['geometry_phase_'+category]+=1;cnt['receipt_duplicate_slots']+=len(hits)-1
 if category in ('CONFLICT','UNAVAILABLE_GATE'):continue
 zs=[]
 for m in range(3):
  a,b=old[di,gid,m,ph][1],new[di,gid,m,ph][1];g=gcount[f'{category}/model{m}'];g['geometry_phases']+=1
  if a is None:g['unestimable']+=1;zs.append(None);continue
  # z = conditional depth / conditional error; independently verify table's reported value and gain.
  for v in (a,b):assert len(v)==4 and math.isclose(v[0]/v[1],v[2],abs_tol=1e-10,rel_tol=1e-10) and math.isclose(v[2]**2,v[3],abs_tol=1e-8,rel_tol=1e-9)
  z0,z1=a[2],b[2];zs.append((z0,z1));g['finite']+=1;g['z_reduced']+=z1<z0;g['abs_z_reduced']+=abs(z1)<abs(z0);g['positive_before']+=z0>0;g['positive_after']+=z1>0;g['positive_to_nonpositive']+=z0>0>=z1;g['nonpositive_to_positive']+=z0<=0<z1
  for z in (3,5):g[f'before_ge{z}']+=z0>=z;g[f'after_ge{z}']+=z1>=z;g[f'fall_below{z}']+=z0>=z>z1;g[f'rise_above{z}']+=z0<z<=z1
  rows.append((category,di,gid,ph,m,repr(z0),repr(z1)))
 if all(z is not None for z in zs):
  cnt[category+'_all_models_finite']+=1;cnt[category+'_all_models_reduced']+=all(b<a for a,b in zs);cnt[category+'_all_models_positive_before']+=all(a>0 for a,b in zs);cnt[category+'_all_models_positive_after']+=all(b>0 for a,b in zs);cnt[category+'_all_models_positive_to_nonpositive']+=all(a>0>=b for a,b in zs)
(P/'LOCAL_PAIR.tsv').write_text(''.join('\t'.join(map(str,x))+'\n'for x in rows))
print(json.dumps({'scope':plan['scope'],'counts':dict(cnt),'by_model':{k:dict(v)for k,v in sorted(gcount.items())},'FAP':None,'FPP':None,'NFPP':None,'protected_access':False,'original_gate_unchanged':True},indent=2,sort_keys=True))
