import ast,pathlib,json,zipfile,hashlib,collections,math
P=pathlib.Path(__file__).parent;R=P.parent;H=lambda b:hashlib.sha256(b).hexdigest()
source=ast.parse((R/'terminal-history-binding/verify.py').read_text())
archives=next(ast.literal_eval(a.value)for a in source.body if isinstance(a,ast.Assign)and any(isinstance(t,ast.Name)and t.id=='ARCHIVES'for t in a.targets))
assert len(archives)==7
def finite(x):return type(x)in (float,int)and math.isfinite(x)
bands=['STANDARD','SHORT_REVIEW_ONLY','ULTRA_REVIEW_ONLY','DENSE_PHASE_REVIEW_ONLY']
refits=[('ASTROPY_REFIT','ASTROPY_FIXED_LOGLIKELIHOOD_V1'),('ALTERNATE_REFIT','KOTLIN_FIXED_SIGNAL_RESIDUE_V1')]
records={};counts=collections.Counter();reason=collections.Counter()
for name,expected in archives.items():
 p=R/name;assert H(p.read_bytes())==expected
 with zipfile.ZipFile(p)as z:
  for n in sorted(z.namelist()):
   if n.endswith('terminal-receipt.json'):
    b=z.read(n);h=H(b)
    if h not in records:records[h]=json.loads(b)
assert len(records)==8
matrix=[];product_sets=set();partial_sets=set();campaigns=collections.Counter();row_admissions=[];typed=collections.defaultdict(list);typed_sets=collections.defaultdict(set);structural=collections.Counter();unavailable=collections.Counter()
for h,r in sorted(records.items()):
 e=r['terminalFamilyEndpoint'];assert e['status']=='UNRESOLVED' and e['completeFamilyMaximum'] is None and not e['calibrationEligible']
 products=tuple(sorted((p['lane'],p['sha256'])for p in r['verifiedProducts']));product_sets.add(products)
 campaigns[r['campaign']]+=1
 l=r['analysisLaneTrace']['lanes'];lookup=collections.defaultdict(list)
 for x in l:
  if x['pass']==1:lookup[x['lane']].append(x)
 scores=[];why=[]
 for band in bands:
  a=lookup[band];d=a[0].get('detail',{})if len(a)==1 else {}
  algorithm='SINTESYS_BLS_512_PHASE_HALF_CELL_V1'if band=='DENSE_PHASE_REVIEW_ONLY'else'SINTESYS_BLS_256_PHASE_V1'
  ok=(len(a)==1 and a[0]['status']=='GRID_RETURNED_COMPLETE' and d.get('executed')is True and d.get('algorithmRevision')==algorithm and d.get('statisticId')=='KOTLIN_WEIGHTED_SIGNAL_RESIDUE_V1' and d.get('uncensoredSdeStatisticId')=='KOTLIN_BLS_GRID_SDE_V1' and d.get('weightingMode')=='WEIGHTED_FLUX_ERR' and d.get('orderedScoreReadbackStatus')=='COMPLETE_COMMITTED_SCORE_WORDS_VERIFIED' and d.get('scoreEvidenceStatus')=='FINITE_UNCENSORED_GRID_STATISTICS' and d.get('remainingGridPoints')==0 and type(d.get('requiredGridPoints'))is int and d['requiredGridPoints']>0 and d.get('requestedGridPoints')==d.get('completedGridPoints')==d['requiredGridPoints'] and finite(d.get('uncensoredBlsSde')))
  if ok:counts[band]+=1;scores.append(float(d['uncensoredBlsSde']))
  else:
   absent=(r['campaign']=='INDEX_ROSTER' and band in ['SHORT_REVIEW_ONLY','ULTRA_REVIEW_ONLY','DENSE_PHASE_REVIEW_ONLY'] and len(a)==1 and a[0]['status']=='NOT_APPLICABLE_TO_DECLARED_POLICY')
   if absent:structural[band]+=1;scores.append('STRUCTURAL')
   else:why.append(band);scores.append(None);unavailable[band]+=1
 for lane,stat in refits:
  a=lookup[lane];d=(a[0].get('detail',{}).get('discoveryScoreEvidence')or{})if len(a)==1 else{}
  mx=d.get('observedWeightingLaneMaxima',[]);n=d.get('requestedRanks')
  ok=(len(a)==1 and a[0]['status']=='RANKS_RETURNED' and d.get('scope')=='SELECTED_A_RANKS_ONLY_NOT_FULL_SEARCH_FAMILY' and d.get('lane')==stat and d.get('status')=='ALL_SELECTED_RANK_RAW_SCORES_RETAINED' and type(n)is int and n>0 and d.get('returnedRanks')==d.get('retainedASealsInReturnedRanks')==d.get('finiteRawScoreRanks')==n and d.get('unavailableRawScoreRanks')==d.get('noEstimableWindowZeroConventionRanks')==d.get('nonrepresentableWindowScoreUnavailableRanks')==0 and len(mx)==1 and mx[0].get('weightingMode')=='WEIGHTED_FLUX_ERR' and mx[0].get('finiteScoredRanks')==n and finite(mx[0].get('observedMaximumRawScore')))
  if ok:counts[lane]+=1;scores.append(float(mx[0]['observedMaximumRawScore']))
  else:
   absent=(r['campaign']=='INDEX_ROSTER' and lane=='ALTERNATE_REFIT' and len(a)==1 and a[0]['status']=='NOT_APPLICABLE_TO_NOMINATION_POLICY' and a[0].get('detail',{}).get('reason')=='NON_NATIVE_HARMONIC_REVIEW_DISABLED')
   if absent:structural[lane]+=1;scores.append('STRUCTURAL')
   else:why.append(lane);scores.append(None);unavailable[lane]+=1
 for k in why:reason[k]+=1
 row_admissions.append(len(scores)-len(why))
 if not why:typed[r["campaign"]].append(scores);typed_sets[r["campaign"]].add(products)
assert sum(map(len,typed.values()))==8 and sum(structural.values())==12 and not unavailable
# All rectangles are partial; never pool distinct campaigns or release ranks/probabilities.
def rank(rows):
 n=len(rows);m=len(rows[0]);u=[min(sum(isinstance(r[j],float) and r[j]>=x[j] for r in rows) if isinstance(x[j],float) else n for j in range(m)) for x in rows];return u,[sum(z<=q for z in u) for q in u]
comparison={}
for c,rows in typed.items():
 u,v=rank(rows);a,b=rank([[x[0]] for x in rows]);comparison[c]={'partial_rows':len(rows),'distinct_product_sets':len(typed_sets[c]),'structural_absences':sum(x=='STRUCTURAL' for r in rows for x in r),'min_rank_equals_STANDARD_rows':sum(x==y for x,y in zip(u,a)),'pairwise_order_inversions':sum((u[i]-u[j])*(a[i]-a[j])<0 for i in range(len(rows)) for j in range(i))}
# Local transient anonymous input; no identities or ranks are published.
(P/'LOCAL_ACTUAL.tsv').write_text(''.join(c+'\t'+'\t'.join(map(str,row))+'\n' for c in sorted(typed) for row in typed[c]))
print(json.dumps({'public_receipts':len(records),'typed_partial_rows':sum(map(len,typed.values())),'structural_absence_count':dict(structural),'unavailable_in_this_limited_rectangle':dict(unavailable),'comparison_by_campaign':comparison,'fully_observed_terminal_rows':0,'scientific_exchangeability_certified':False,'FAP':None,'FPP':None,'NFPP':None},sort_keys=True,indent=2))
