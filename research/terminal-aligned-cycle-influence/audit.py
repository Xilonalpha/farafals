import collections as C,gzip,hashlib,json,math,pathlib,struct
P=pathlib.Path(__file__).parent;R=P.parent;H=lambda b:hashlib.sha256(b).hexdigest()
raw=(R/'terminal-raw-phase-preimages/LOCAL_PHASE_PREIMAGES.json.gz').read_bytes();assert H(raw)==json.loads((P/'PLAN.json').read_text())['input_sha256']
rr=json.loads(gzip.decompress(raw));assert len(rr)==412
g=C.defaultdict(dict);seen=set()
for r in rr:
 if r['side']!='B':continue
 k=(r['tic'],r['pass'],r['receipt_sha256']);q=r['phase'];p=q['percent'];assert (k,p)not in seen;seen.add((k,p))
 a=bytes.fromhex(r['raw_hex'])
 if not a:g[k][p]=None;assert q['gateCovered']==0;continue
 assert H(a)==q['operandsSha256'];events={}
 for phase,cycle,n,hits,base,noise,amp,rho,deficit,var,inflation,supported in struct.iter_unpack('>iqii7d?',a):
  assert phase==p
  if n<2:continue
  assert cycle not in events and var>0 and inflation>=1
  events[cycle]=(deficit,var*inflation,bool(supported))
 assert len(events)==q['gateCovered'] and sum(x[2]for x in events.values())==q['gateSupported'];g[k][p]=events
assert len(g)==100 and all(set(x)=={0,25,50,75}for x in g.values())
def score(e,k=None):
 z=[v for i,v in e.items()if i!=k]
 if not z:return None
 d=math.fsum(x[0]for x in z);v=math.fsum(x[1]for x in z);s=math.fsum(math.sqrt(x[1])for x in z)
 return d/math.sqrt(v),d/s
def margins(g,k=None):
 v=[score(g[p],k)for p in (0,25,50,75)]
 if any(x is None for x in v):return None
 return tuple(v[0][j]-max(c[j]for c in v[1:])for j in range(2))
c=C.Counter();data=[];res=[]
for idx,(rid,m)in enumerate(sorted(g.items())):
 c['routes']+=1
 if any(v is None for v in m.values()):c['incomplete']+=1;continue
 c['complete']+=1;hit=any(v[2]for p in (25,50,75)for v in m[p].values())
 common=set.intersection(*(set(v)for v in m.values()));union=set.union(*(set(v)for v in m.values()))
 full=margins(m);assert full is not None
 kind='control_hit'if hit else 'no_control_hit';c[kind]+=1
 c['cycles_common']+=len(common);c['cycles_union']+=len(union);c['routes_without_common_cycle']+=not common
 for p,ev in sorted(m.items()):
  for k,(d,v,h)in sorted(ev.items()):data.append((idx,p,k,d,v))
 for typ,ks in [('common',common),('union',union)]:
  scores=[margins(m,k)for k in sorted(ks)];finite=[z for z in scores if z is not None];c[typ+'_deletions']+=len(ks);c[typ+'_nonestimable']+=len(scores)-len(finite)
  for j,scale in enumerate(('diag','max_sd')):
   win=full[j]>0;c[kind+'_'+typ+'_'+scale+'_full_win']+=win
   c[kind+'_'+typ+'_'+scale+'_robust_win']+=win and bool(finite)and len(finite)==len(scores) and all(z[j]>0 for z in finite)
   c[kind+'_'+typ+'_'+scale+'_win_lost_after_deletion']+=win and any(z[j]<=0 for z in finite)
   c[kind+'_'+typ+'_'+scale+'_nonwin_becomes_win']+=not win and any(z[j]>0 for z in finite)
  c[kind+'_'+typ+'_both_full_win']+=all(x>0 for x in full)
  c[kind+'_'+typ+'_both_robust_win']+=all(x>0 for x in full)and bool(finite)and len(finite)==len(scores)and all(all(x>0 for x in z)for z in finite)
  if typ=='union':
   res.append([idx,*full,len(ks),len(finite),*(min(z[j]for z in finite)if finite else None for j in range(2)),*(max(z[j]for z in finite)if finite else None for j in range(2))])
with (P/'LOCAL_INPUT.tsv').open('w')as f:
 for v in data:f.write('\t'.join(map(str,v))+'\n')
(P/'LOCAL_EXPECTED.json').write_text(json.dumps(res,allow_nan=False,separators=(',',':'))+'\n')
print(json.dumps(dict(scope='ACTUAL_FIXED_B_ALIGNED_CYCLE_DELETION_DIAGNOSTIC_NOT_CALIBRATION',counts=dict(c),input_sha256=H(raw),local_expected_sha256=H((P/'LOCAL_EXPECTED.json').read_bytes()),calibrationEligible=False,original_gate_unchanged=True,protected_access=False,FAP=None,FPP=None,NFPP=None),sort_keys=True,indent=2))
