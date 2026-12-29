import csv,json,math,statistics,pathlib
D=pathlib.Path('.'); rows=list(csv.DictReader(open('frozen.tsv'),delimiter='\t'))
print('tic\tN\tseed\toriginal_FPP\tlogFPP\tstable_conditional_FPP\tlogPlanet\tfinite_underflow\tzero_evidence\tESS_min\tESS_median\tESS_max\twinning_scenario\twinner_ESS\twinner_max_weight\tmatching_scenario_logZ\tseconds')
for r in rows:
 t=r['tic']
 for n in [10000,100000]:
  log=(D/f'run-{t}-{n}.log').read_text(); valid={v['seed']:v for v in [json.loads(l.removeprefix('RESULT ')) for l in log.splitlines() if l.startswith('RESULT ')]}
  for seed in [93731,93732]:
   if seed not in valid:print(t,n,seed,'UNAVAILABLE',sep='\t');continue
   d=valid[seed];p=list(csv.DictReader(open(D/t/f'scenarios-{n}-{seed}.csv'))); w=list(csv.DictReader(open(D/t/f'weights-{n}-{seed}.tsv'),delimiter='\t')); ess=[float(x['ESS']) for x in w if x['ESS'] and math.isfinite(float(x['ESS']))];match=len(p)==len(w) and all(float(x['lnZ'])==float(y['lnZ']) for x,y in zip(p,w));winner=max(range(len(p)),key=lambda i:float(p[i]['lnZ']));print(t,n,seed,d['original_FPP'],d['logFPP'],d['FPP_stable'],d['logPlanet'],d['finite_evidence_underflow_count'],d['zero_evidence_count'],min(ess),statistics.median(ess),max(ess),p[winner]['scenario'],w[winner]['ESS'] if match else 'NA',w[winner]['max_weight'] if match else 'NA',match,d['seconds'],sep='\t')
