"""All four same-period actual A-only standard/native rank1 comparisons."""
from pathlib import Path
import ast,collections as C,hashlib,json,math,struct,sys,zipfile
import numpy as np
H=lambda b:hashlib.sha256(b).hexdigest()
base=Path(sys.argv[1]);here=Path(__file__).parent
def read(p,sha):
 b=p.read_bytes();assert H(b)==sha,p;return b
read(here/'PLAN.json','a98cef7759148d01d3925c3337b5d9bf5b2c02f10a176b36d54a767c08136ded')
raw=read(base/'terminal-direct-gate-capture/ACTUAL_DIRECT.bin','dc09e9c60294a83a76b09904836522d887d60551f8efb3a1d9528912ac05eab8')
prepared=json.loads(read(base/'terminal-direct-gate-capture/PREPARED.json','ec94dfbe32e44954dbe1f65c3a03062ac0800de2f028fb9dbd43cb21e2252dcf'))
ledger=json.loads(read(base/'OBSERVED_TERMINAL_VECTOR.json','1c92d66586d2644d46400f461d3936b9ba5a540dd586f823d216d91f458648c4'))
src=read(base/'terminal-gate-window-capture/independent_digest.py','37885d15aec06b6882c8bee4d450e7b403cd1a1cbff5499423a2068cf4028e79').decode()
node=next(x for x in ast.parse(src).body if isinstance(x,ast.FunctionDef) and x.name=='phase_measure')
exec(compile(ast.Module(body=[node],type_ignores=[]),'prior_exact_scalar_gate','exec'))
# Same original measurement algorithm, retain event membership and operands only.
s='\n'.join(src.splitlines()[node.lineno-1:node.end_lineno])
s=s.replace('def phase_measure(', 'def phase_detail(').replace('ins=C.defaultdict(list);outside=[];mask=[]','ins=C.defaultdict(list);outside=[];mask=[];indices=C.defaultdict(list)').replace('for t,y,e in rows:', 'for i,(t,y,e) in enumerate(rows):').replace('if inside:ins[k].append((y,e))','if inside:ins[k].append((y,e));indices[k].append(i)').replace('if len(event)>=2:events.append((k,len(event),deficit,3*denom,hit))','if len(event)>=2:events.append((k,len(event),deficit,3*denom,hit,hits,base,noise,amplitude,rho,variance,inflation,indices[k]))')
exec(compile(s,'prior_exact_scalar_gate_with_membership','exec'))
assert raw[:4]==b'DGC1';n=struct.unpack_from('>i',raw,4)[0];assert n==4;i=8;data={}
for _ in range(n):
 tic,pn,nr=struct.unpack_from('>qii',raw,i);i+=16
 a=np.frombuffer(raw,'>f8',count=nr*5,offset=i).reshape(nr,5).astype(float);i+=nr*5*8;data[tic,pn]=a[:,:3]
# The remainder of the pinned DGC1 file includes the independently verified direct route roster.
direct={(x['tic'],x['pass']):x for x in prepared['routes'] if x['lane']=='STANDARD_DIRECT'}
assert set(data)==set(direct)
cases={15363900:('actual-app-success.zip','b7f964e89a220db0db220a22074fbc90fb9bee8978fc4dbda71a700210a3b551','terminal-output/custody/'),231717326:('exact-app-residual-success.zip','44c80870a5fd78a5dc51c625227742ae1be07ba5868339d0a071fa4f8ff882e0','terminal-output/231717326/custody/'),259377017:('exact-app-residual-success.zip','44c80870a5fd78a5dc51c625227742ae1be07ba5868339d0a071fa4f8ff882e0','terminal-output/259377017/custody/')}
def bits(x):return struct.pack('>d',x).hex()
output=[];global_phases=0;global_events=0;global_changes=[]
for tic,(name,sha,prefix) in cases.items():
 read(base/name,sha)
 with zipfile.ZipFile(base/name) as z:
  r=json.loads(z.read(prefix+'terminal-receipt.json'));rv={}
  for h in r['unpromotedEvidenceSha256']:
   b=z.read(next(n for n in z.namelist() if n.startswith(prefix+'reviews/') and n.endswith('/'+h+'.json')));assert H(b)==h;rv[h]=json.loads(b)
  for g in r['completedGrids']:
   if g['band']!='STANDARD':continue
   pn=g['pass']
   h,v=next((h,v) for h,v in rv.items() if (v.get('reviewLane')=='PREHISTORY_CANDIDATE_RAW' and v.get('reviewPass')==pn) or (v.get('reviewLane') is None and v['diagnostic'].get('pass')==pn))
   d=v['diagnostic']
   if 'candidateRawJson' in d:assert H(d['candidateRawJson'].encode())==d['candidateBytesSha256'];d=json.loads(d['candidateRawJson'])
   nr=d['astropyBls']['trialOutcomes'][0];assert nr['rank']==1 and H(nr['aSealPayload'].encode())==nr['aSealSha256'];nb=nr['box']
   sc=[g[k] for k in ('winnerPeriodDays','winnerEpochBtjd','winnerDurationHours','winnerDepthPpm')]
   nc=[nb[k] for k in ('periodDays','epochBtjd','durationHours','relativeDepth')];nc[3]*=1e6;assert nc[3]/1e6==nb['relativeDepth']
   assert bits(sc[0])==bits(nc[0])
   # Cross-check actual A clocks against both prior numerical ledger entries.
   for lane,rank,clock in [('STANDARD_DIRECT',None,sc),('NATIVE',1,nc)]:
    old=next(x for x in ledger['rows'] if x['tic']==tic and x['pass']==pn and x['lane']==lane and x['rank']==rank)
    assert old['clock_binary64']==list(map(bits,clock[:3]))
   rows=[tuple(map(float,x)) for x in data[tic,pn]];steps=sorted(b[0]-a[0] for a,b in zip(rows,rows[1:]));gap=steps[len(steps)//2]+steps[(len(steps)-1)//2]
   specs=[sc,nc];rs=[];stats=[]
   for clock in specs:
    p,e,hours,ppm=clock
    out=[]
    for phase in (0,25,50,75):
     d0=phase_measure(e,p,hours,ppm/1e6,phase);d1=phase_detail(e,p,hours,ppm/1e6,phase)
     assert (d0 is None)==(d1 is None)
     if d0:assert d0[:7]==d1[:7] and [tuple(a[:5]) for a in d1[7]]==d0[7]
     out.append(d1)
    assert out[0] is not None
    stats.append([out[0][0],out[0][1],max((x[1] for x in out[1:] if x is not None),default=0)])
    rs.append(out)
   assert stats[0]==direct[tic,pn]['expected'][1:]
   assert stats[1]==[nb['coveredB'],nb['supportedB'],nb['controlB']]
   assert [(0,0) if x is None else (x[0],x[1]) for x in rs[1][1:]]==[(v['covered'],v['hits']) for v in nb['B_phaseControls']]
   phases=[]
   for phase,sr,nn in zip((0,25,50,75),*rs,strict=True):
    global_phases+=1
    oldevents={} if sr is None else {a[0]:a for a in sr[7]}
    newevents={} if nn is None else {a[0]:a for a in nn[7]}
    pr=[]
    for cycle in sorted(oldevents.keys()|newevents.keys()):
     a=oldevents.get(cycle);b=newevents.get(cycle)
     if a is None or b is None:
      pr.append({'cycle':cycle,'state':'UNPAIRED_COVERED_EVENT','standard_covered':a is not None,'native_covered':b is not None});continue
     global_events+=1
     common=set(a[-1])&set(b[-1]);only_s=set(a[-1])-common;only_n=set(b[-1])-common
     d_common=len(common)*(b[6]-a[6]);d_add=math.fsum(b[6]-rows[k][1] for k in only_n);d_remove=math.fsum(a[6]-rows[k][1] for k in only_s)
     delta=b[2]-a[2];prediction=d_common+d_add-d_remove
     assert math.isclose(delta,prediction,rel_tol=1e-10,abs_tol=1e-12)
     ev={'cycle':cycle,'state':'PAIRED_COVERED_EVENT','standard_rows':a[1],'native_rows':b[1],'common_rows':len(common),'standard_only':len(only_s),'native_only':len(only_n),'standard_hit':a[4],'native_hit':b[4],
      'standard_individually_supported_rows':a[5],'native_individually_supported_rows':b[5],'standard_drop_sum':a[2],'native_drop_sum':b[2],'standard_required_drop_sum':a[3],'native_required_drop_sum':b[3],
      'common_row_baseline_delta':d_common,'native_added_drop':d_add,'standard_removed_drop':d_remove,'drop_delta':delta,'residual_arithmetic_error':delta-prediction}
     if a[4]!=b[4]:global_changes.append({'tic':tic,'pass':pn,'phase':phase,**ev})
     pr.append(ev)
    phases.append({'phase_percent':phase,'standard_measured':sr is not None,'native_measured':nn is not None,'paired_covered_events':sum(x['state']=='PAIRED_COVERED_EVENT' for x in pr),'events':pr})
   output.append({'tic':tic,'pass':pn,'standard_clock':sc,'native_clock':nc,'epoch_shift_minutes':(nc[1]-sc[1])*1440,'standard_counts':stats[0],'native_counts':stats[1],'phases':phases})
assert len(output)==4
print(json.dumps({'scope':'ACTUAL_SAME_PERIOD_GATE_MEMBERSHIP_DECOMPOSITION_NOT_FAP','input_sha256':H(raw),'paired_clock_cases':len(output),'phase_pairs':global_phases,'paired_covered_events':global_events,'changed_hit_decisions':global_changes,'cases':output,'FAP':None,'FPP':None,'NFPP':None,'protected_access':False},indent=2,sort_keys=True,allow_nan=False))
