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
matrix=[];product_sets=set();partial_sets=set();campaigns=collections.Counter();row_admissions=[]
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
  else:why.append(band);scores.append(None)
 for lane,stat in refits:
  a=lookup[lane];d=(a[0].get('detail',{}).get('discoveryScoreEvidence')or{})if len(a)==1 else{}
  mx=d.get('observedWeightingLaneMaxima',[]);n=d.get('requestedRanks')
  ok=(len(a)==1 and a[0]['status']=='RANKS_RETURNED' and d.get('scope')=='SELECTED_A_RANKS_ONLY_NOT_FULL_SEARCH_FAMILY' and d.get('lane')==stat and d.get('status')=='ALL_SELECTED_RANK_RAW_SCORES_RETAINED' and type(n)is int and n>0 and d.get('returnedRanks')==d.get('retainedASealsInReturnedRanks')==d.get('finiteRawScoreRanks')==n and d.get('unavailableRawScoreRanks')==d.get('noEstimableWindowZeroConventionRanks')==d.get('nonrepresentableWindowScoreUnavailableRanks')==0 and len(mx)==1 and mx[0].get('weightingMode')=='WEIGHTED_FLUX_ERR' and mx[0].get('finiteScoredRanks')==n and finite(mx[0].get('observedMaximumRawScore')))
  if ok:counts[lane]+=1;scores.append(float(mx[0]['observedMaximumRawScore']))
  else:why.append(lane);scores.append(None)
 for k in why:reason[k]+=1
 row_admissions.append(len(scores)-len(why))
 if not why:matrix.append(scores);partial_sets.add(products)
# No actual tail count or probability exported. Sorted anonymous rows only.
(P/'PARTIAL_INPUT.tsv').write_text(''.join('\t'.join(map(repr,r))+'\n'for r in matrix))
out={'public_receipts':len(records),'unique_underlying_product_pair_sets':len(product_sets),'complete_full_family_rows':0,'scientific_exchangeability_certified':False,'complete_partial_rows':len(matrix),'unique_underlying_product_sets_in_partial_rows':len(partial_sets),'admitted_cells_by_column':dict(counts),'missing_cells_by_column':dict(reason),'partial_cell_count_distribution':dict(collections.Counter(row_admissions)),'campaign_count':dict(campaigns),'partial_input_sha256':H((P/'PARTIAL_INPUT.tsv').read_bytes()),'FAP':None,'FPP':None,'NFPP':None,'protected_data_accessed':False,'photometry_accessed':False}
print(json.dumps(out,sort_keys=True,indent=2))
