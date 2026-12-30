import collections as C, gzip, hashlib, json, math, pathlib,struct, decimal
P=pathlib.Path(__file__).parent;R=P.parent;H=lambda b:hashlib.sha256(b).hexdigest();plan=json.loads((P/'PLAN.json').read_text());raw=(R/'terminal-raw-phase-preimages/LOCAL_PHASE_PREIMAGES.json.gz').read_bytes();assert H(raw)==plan['input_sha256']; D=decimal.Decimal; decimal.getcontext().prec=60
receipts=json.loads(gzip.decompress(raw));assert len(receipts)==412
phases={};counts=C.Counter();groups=C.defaultdict(dict);kotlin=[]
for r in receipts:
 if r['side']!='B':continue
 q=r['phase'];key=(r['tic'],r['pass'],r['receipt_sha256']);p=q['percent'];assert p not in groups[key]
 c=q['gateCovered'];h=q['gateSupported'];b=bytes.fromhex(r['raw_hex']);counts['phases']+=1
 if not b:assert c==h==0 and q['status']=='UNAVAILABLE_NO_GATE_OPERANDS';groups[key][p]=None;counts['unavailable']+=1;continue
 assert H(b)==q['operandsSha256'];ev=[e for e in struct.iter_unpack('>iqii7d?',b)if e[2]>=2];assert len(ev)==c and sum(e[-1] for e in ev)==h
 # The retained original screening scales are conditional. No cross-event covariance was measured.
 ds=[D(e[8]) for e in ev];ss=[(D(e[9])*D(e[10])).sqrt() for e in ev];assert all(s>0 for s in ss)
 d=sum(ds);sum_s=sum(ss);sum_v=sum(s*s for s in ss);diag=d/sum_v.sqrt();worst=d/sum_s;peak=max(x/s for x,s in zip(ds,ss));lo=max(D(0),2*max(ss)-sum_s)
 # Absolute diagnostic bound: all correlations +1 attains upper SD; triangle reverse inequality bounds lower SD.
 assert abs(worst)<=abs(diag)+D('1e-50') and min(x/s for x,s in zip(ds,ss))<=worst<=peak
 loo=[(d-x)/(sum_v-s*s).sqrt()for x,s in zip(ds,ss)]if c>1 else []
 values=[float(w)for w in (diag,worst,peak,lo)]+[float(min(loo)) if loo else None,float(max(loo)) if loo else None];assert all(x is None or math.isfinite(x)for x in values)
 ordinal=len(kotlin);kotlin.append((ordinal,ev,values));groups[key][p]=(c,h,*values);counts['measured']+=1;counts['covered_event_instances']+=c;counts['negative_total_with_hit']+=d<0 and h>0;counts['positive_total_no_hit']+=d>0 and h==0;counts['lower_sd_zero']+=lo==0;counts['leave_one_sign_sensitive']+=bool(loo and min(loo)<0<max(loo))
for key,g in groups.items():
 assert set(g)=={0,25,50,75};counts['routes']+=1
 if any(x is None for x in g.values()):counts['incomplete_routes']+=1;continue
 counts['complete_routes']+=1;primary=g[0];controls=[g[i]for i in (25,50,75)];alert=any(x[1]>0 for x in controls);prefix='control_hit' if alert else 'no_control_hit';counts[prefix+'_routes']+=1
 if primary[0]>= (3 if key[1]==1 else 4) and primary[1]==primary[0] and not alert:counts['all_event_repeat_count_condition']+=1
 # compare strict ordering (ties are not wins) using each unchanged phase geometry. Not an acceptance rule.
 order=[primary[j]>max(x[j]for x in controls)for j in (2,3,4)]
 for name,value in zip(('diagonal','maximum_sd','individual_peak'),order):counts[prefix+'_primary_above_all_'+name]+=value
 counts[prefix+'_diag_vs_maximum_sd_order_disagreement']+=order[0]!=order[1];counts[prefix+'_diag_vs_peak_order_disagreement']+=order[0]!=order[2];counts[prefix+'_both_accumulations_above_controls']+=order[0] and order[1]
 counts[prefix+'_primary_positive_and_partial_support']+=primary[2]>0 and 0<primary[1]<primary[0]
 counts[prefix+'_primary_positive_and_no_support']+=primary[2]>0 and primary[1]==0
 assert primary[0]>0
# serialize only local numerical data for independent Kotlin audit
with (P/'LOCAL_INPUT.tsv').open('w')as f:
 for ordinal,ev,values in kotlin:
  f.write('\t'.join([str(ordinal),str(len(ev)),*[repr(x) if x is not None else 'NULL' for x in values],*[','.join(repr(e[i])for i in (8,9,10))for e in ev]])+'\n')
print(json.dumps({'scope':plan['scope'],'counts':dict(counts),'FAP':None,'FPP':None,'NFPP':None,'protected_access':False,'original_gate_unchanged':True},indent=2,sort_keys=True))
