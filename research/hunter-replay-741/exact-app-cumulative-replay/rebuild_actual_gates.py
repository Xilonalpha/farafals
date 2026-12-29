"""Verify actual captured fixed-clock gate operands from pinned public FITS; no new search."""
import ast,collections as C,hashlib,json,math,struct,sys,zipfile
from pathlib import Path
import numpy as np
H=lambda b:hashlib.sha256(b).hexdigest()
base=Path(sys.argv[1]); new=base/'exact-app-cumulative-replay/new.zip'
pins={'audit_sap_depth.py':('hdus','0dfc03840cc9848a7ad7a39a22b9263382cbe3583ff48532fda9f3940166a505'),
'upstream_physical.py':('flatten mask','f32e16d92e6da3e06604fe40088443d97c12f6875a80104f1f50f6b7d484943c'),
'upstream_residual_raw.py':('grouped','dfbad29c91823bba5ceb71665537e04e1583fbf2ab6d5e6dd2bebb3e8605543d'),
'terminal-gate-window-capture/independent_digest.py':('phase_measure','37885d15aec06b6882c8bee4d450e7b403cd1a1cbff5499423a2068cf4028e79')}
for f,(names,sha) in pins.items():
 b=(base/f).read_bytes();assert H(b)==sha
 funcs=[n for n in ast.parse(b).body if isinstance(n,ast.FunctionDef) and n.name in names.split()];assert len(funcs)==len(names.split())
 exec(compile(ast.Module(body=funcs,type_ignores=[]),f,'exec'),globals())
assert H(new.read_bytes())=='723c99ba0769ed1339a648472335999b550783b6f26a593fff28cb3c057d0d18'
z=zipfile.ZipFile(new); assert z.testzip() is None
cases={231717326:('public-terminal-231717326-52347294161.zip','cec3f599f28d527463127e935f89907997e77f823d65b83a046ec22ea2673a32'),259377017:('public-terminal-259377017-52355857752.zip','4bf4a64596436808c388661d3135554506e96690c2e037f8b955f7fdbf933675')}
def rawbits(x):return struct.unpack('>d',struct.pack('>q',int(x)))[0]
def eq(a,b):return a is b if a is None or b is None else struct.pack('>d',a)==struct.pack('>d',b)
def walk(x,anc=()):
 if isinstance(x,list):
  for y in x:yield from walk(y,anc)
 elif isinstance(x,dict):
  if x.get('scope') in ('ACTUAL_FIXED_A_GATE_OPERANDS_NOT_FAP','ACTUAL_FIXED_B_GATE_OPERANDS_NOT_FAP'):yield x,anc
  for k,y in x.items():
   if k=='candidateRawJson' and isinstance(y,str):
    assert H(y.encode())==x['candidateBytesSha256'];yield from walk(json.loads(y),anc+(x,))
   else:yield from walk(y,anc+(x,))
result={}
for tic,(name,sha) in cases.items():
 assert H((base/name).read_bytes())==sha
 prefix=f'terminal-output/{tic}/custody/'
 r=json.loads(z.read(prefix+'terminal-receipt.json')); data={}
 with zipfile.ZipFile(base/name) as orig:
  for prod in r['verifiedProducts']:
   raw=orig.read('terminal-output/custody/fits/'+prod['sha256']+'.fits');assert H(raw)==prod['sha256']
   hh=list(hdus(raw));h=hh[1][0];assert hh[0][0]['TICID']==h['TICID']==str(tic) and h['TIMESYS']=='TDB' and float(h['BJDREFI'])==2457000 and float(h['BJDREFF'])==0 and abs(float(h['TIMEDEL'])*86400-120)<.5
   dt=np.dtype([(h['TTYPE'+str(i)],{'D':'>f8','E':'>f4','J':'>i4'}[h['TFORM'+str(i)]]) for i in range(1,int(h['TFIELDS'])+1)]);assert dt.itemsize==int(h['NAXIS1'])
   a=np.frombuffer(hh[1][1],dtype=dt,count=int(h['NAXIS2']));t,f,s=(a[k].astype(float) for k in ('TIME','PDCSAP_FLUX','PDCSAP_FLUX_ERR'))
   ok=(a['QUALITY']==0)&np.isfinite(t)&np.isfinite(f)&np.isfinite(s)&(s>0);assert int(ok.sum())==prod['rawCadences']
   series=grouped((t[ok],f[ok],s[ok])) if tic==231717326 else flatten((t[ok],f[ok],s[ok]),None)
   assert len(series[0])==prod['retainedCadences'];data[(1,prod['lane'][-1])]=series
 if tic==231717326:
  q=next(v['detail']['mask'] for v in r['analysisLaneTrace']['lanes'] if v['pass']==1 and v['lane']=='RESIDUAL_CONTINUATION')
  for side in 'AB':data[(2,side)]=mask(data[(1,side)],q['periodDays'],q['epochBtjd'],q['durationHours'])
 # Derive all route clocks exclusively from same-receipt raw words or the immediate sealed box.
 values=[r]+[json.loads(z.read(n)) for n in z.namelist() if n.startswith(prefix+'reviews/') and n.endswith('.json')]
 unique={};occ=0
 for root in values:
  for v,anc in walk(root):
   occ+=1;passes={int(a[k]) for a in anc for k in ('pass','reviewPass') if isinstance(a.get(k),int)}
   assert len(passes)==1,(tic,passes,v.get('route'));pn=passes.pop()
   side='A' if v['scope'].startswith('ACTUAL_FIXED_A') else 'B'
   if 'periodBits' in v:
    p,e,h,d=[rawbits(v[k]) for k in ('periodBits','epochBits','durationHoursBits','relativeDepthBits')]
    assert len(data[(pn,side)][0])==v['inputRows']
   else:
    a=anc[-1];p=a.get('periodDays',a.get('trialPeriodDays'));e=a['epochBtjd'];h=a['durationHours'];d=a['relativeDepth'] if 'relativeDepth' in a else a['depthPpm']/1e6
   clock=(pn,side,p,e,h,d)
   key=json.dumps(v,sort_keys=True)
   if key in unique:assert unique[key][0]==clock
   else:unique[key]=(clock,v)
 counts=C.Counter();mismatches=[]
 for (pn,side,p,e,h,d),v in unique.values():
  rows=list(zip(*data[(pn,side)]));steps=sorted(b[0]-a[0] for a,b in zip(rows,rows[1:]));gap=steps[len(steps)//2]+steps[(len(steps)-1)//2]
  primary=None
  for q in v['phases']:
   phase=q['percent']
   got=phase_measure(e,p,h,d,phase) if phase==0 or primary is not None else None
   if phase==0:primary=got
   if got is None:
    good=q['status']=='UNAVAILABLE_NO_GATE_OPERANDS' and q['gateCovered']==q['gateSupported']==0;counts['unavailable']+=1
   else:
    nc,nh,ne,nf,digest,maximum,minimum,ev=got
    good=(q['status']=='ACTUAL_GATE_OPERANDS_DIGEST' and nc==q['gateCovered'] and nh==q['gateSupported'] and ne==q['allEventsIncludingSingletons'] and nf==q['finiteConditionalRatios'] and ne-nf==q['nonrepresentableConditionalRatios'] and digest==q['operandsSha256'] and eq(maximum,q['maxSignedDeficitOverConditionalScale']) and eq(minimum,q['minSignedDeficitOverConditionalScale']))
    counts['eventInstances']+=ne;counts['measured']+=1
   counts['exact' if good else 'mismatch']+=1
   if not good:mismatches.append({'pass':pn,'side':side,'route':v.get('route','RANK_B'),'phase':phase,'expected':q.get('operandsSha256'),'got':None if got is None else got[4]})
 result[str(tic)]={'uniqueReceipts':len(unique),'occurrences':occ,'scopeCounts':dict(counts),'mismatches':mismatches}
print(json.dumps({'scope':'ACTUAL_CAPTURED_GATE_PREIMAGE_RECONSTRUCTION_NOT_FAP','artifactSha256':H(new.read_bytes()),'sourcePins':{f:h for f,(_,h) in pins.items()},'results':result,'FAP':None,'protectedAccess':False},indent=2,sort_keys=True))

assert all(not x["mismatches"] for x in result.values()), "gate preimage mismatch"
