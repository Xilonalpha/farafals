import ast,pathlib,zipfile,hashlib,json,collections,re,struct,math
P=pathlib.Path(__file__).parent;R=P.parent;H=lambda b:hashlib.sha256(b).hexdigest()
prior=ast.parse((R/'terminal-history-binding/verify.py').read_text())
archives=next(ast.literal_eval(a.value)for a in prior.body if isinstance(a,ast.Assign)and any(isinstance(t,ast.Name)and t.id=='ARCHIVES'for t in a.targets))
records={};raws={};mans={};blobs={}
for f,h in archives.items():
 p=R/f;assert H(p.read_bytes())==h
 with zipfile.ZipFile(p)as z:
  for n in z.namelist():
   if n.endswith('.json'):
    b=z.read(n);s=H(b)
    if n.endswith('terminal-receipt.json'):records.setdefault(s,json.loads(b))
    else:
     q=json.loads(b);raws.setdefault(s,q)
     if n.endswith('/manifest.json')or n=='manifest.json':
      if 'terminalReceiptSha256'in q:
       mans.setdefault(q['terminalReceiptSha256'],[]).append((f,n,q))
   elif n.endswith('.bin'):
    with z.open(n)as zf:
     if zf.read(4)!=b'COH1':continue
    b=z.read(n);blobs.setdefault(H(b),b)
assert len(records)==8
def bits(x):return str(struct.unpack('>q',struct.pack('>d',float(x)))[0])
def finite(x):return type(x)in (float,int)and math.isfinite(x)
C=collections.Counter();lane_counts=collections.Counter();maxcnt=collections.Counter();seal_ids=set();coh_ids=set();manifest=[];local_scores=[]
for rh,r in sorted(records.items()):
 build=(r.get('receiptWriterBuild')or{}).get('source_exact_git_commit')
 exact=isinstance(build,str)and bool(re.fullmatch('[0-9a-f]{40}',build))
 grp='exact_build'if exact else'HOST_ONLY'
 trace={(x['pass'],x['lane']):x for x in r['analysisLaneTrace']['lanes']}
 revs={x['sha256']:raws[x['sha256']]for x in r['terminalFamilyEndpoint']['linkedReviewVerification']}
 common=[(h,q)for h,q in revs.items()if (q.get('diagnostic')or{}).get('scope')=='SHADOW_ALTERNATES_NO_PROMOTION']
 assert len(common)==1
 h,q=common[0];d=q['diagnostic'];p=d['pass'];assert type(p)is int and p==r['analysisLaneTrace']['declaredPasses']
 if p>1:
  C['terminal_reviews_after_pass_1']+=1
  if trace[1,'ALTERNATE_REFIT']['status']=='NOT_APPLICABLE_TO_NOMINATION_POLICY':C['earlier_alt_structurally_not_applicable']+=1
 for lane,rs,e in [('ASTROPY_REFIT',d['astropyBls']['trialOutcomes'],d['astropyBls']['discoveryScoreEvidence']),('ALTERNATE_REFIT',d['alternateRankOutcomes'],d['alternateDiscoveryScoreEvidence'])]:
  assert len(rs)==e['requestedRanks']==e['returnedRanks']==e['retainedASealsInReturnedRanks']==e['finiteRawScoreRanks'] and e['unavailableRawScoreRanks']==0
  assert e['status']=='ALL_SELECTED_RANK_RAW_SCORES_RETAINED'
  by=collections.defaultdict(list)
  for i,a in enumerate(rs,1):
   C['raw_rank_rows']+=1;lane_counts[lane+'/'+grp]+=1
   s=a['discoveryScore'];seal=a['aSealPayload'];digest=a['aSealSha256'];assert isinstance(seal,str)and H(seal.encode())==digest;seal_ids.add(digest);C['A_seal_sha_verified']+=1
   z=json.loads(seal)
   assert z['stage']=='A' and z['rank']==a['rank']==i and z['identity']==a['rankJournalIdentitySha256']==e['rankJournalIdentitySha256'] and z['row']==s and z['periodBits']==bits(a['trialPeriodDays'])
   C['A_seal_geometry_rank_and_row_match']+=1
   assert s['scoreStatus']=='FINITE_UNCENSORED_SCORE' and s['usesHoldoutFlux'] is False and finite(s['rawScore']) and s['rawScoreBits']==bits(s['rawScore']) and s['lane']==e['lane']
   C['A_raw_binary64_score_bits_match']+=1
   by[s['weightingMode']].append(s['rawScore'])
  mx={x['weightingMode']:x for x in e['observedWeightingLaneMaxima']};assert set(mx)==set(by)
  t=trace[p,lane];assert t['status']=='RANKS_RETURNED';te=t['detail']['discoveryScoreEvidence'];assert te==e
  for k,vals in by.items():
   assert mx[k]['finiteScoredRanks']==len(vals) and bits(mx[k]['observedMaximumRawScore'])==bits(max(vals));maxcnt[lane+'/'+grp]+=1
   manifest.append((rh,p,lane,k,bits(max(vals)),len(vals)))
   local_scores.append([str(len(local_scores)+1),lane,grp,str(len(vals)),bits(mx[k]['observedMaximumRawScore']),*[bits(v)for v in vals]])
 for h,q in revs.items():
  if q.get('reviewLane')!='COHERENT_A_ONLY_NOMINATION':continue
  d=q['diagnostic'];C['coherent_review_occurrences']+=1
  assert d['nominationUsesHoldoutFlux']is False and d['conditionalScoreArithmeticComplete']is True and d['rawScoreStatus']=='FINITE_COMPLETED_LOCAL_SEARCH_SCORE' and d['nonrepresentableInformationTemplates']==0
  entries=[]
  for f,n,m in mans.get(rh,[]):
   entries.extend(x for x in m.get('coherentOriginalGridRosters',[])if x['reviewReceiptSha256']==h)
  assert entries and all(x==entries[0]for x in entries);c=entries[0];assert c['sha256']in blobs
  assert c['records']==d['trialPeriods'] and c['finite']==d['evaluatedFiniteInformationTemplates'] and c['nonrepresentable']==d['nonrepresentableInformationTemplates'] and bits(c['maximum'])==bits(d['rawMaximumConditionalWhiteGain'])
  f=blobs[c['sha256']]
  # Each unique archived score surface decoded once; duplicates checked against the first exact summary.
  if c['sha256'] not in coh_ids:
   magic,n,k,origin,f0,df=struct.unpack('>4siiddd',f[:36]);assert magic==b'COH1' and len(f)==36+8*k+24*n and n==c['records']
   vals=list(struct.iter_unpack('>dqq',f[36+8*k:]));assert len(vals)==n and sum(x[1]for x in vals)==c['finite']and sum(x[2]for x in vals)==0 and bits(max(x[0]for x in vals))==bits(c['maximum'])
   coh_ids.add(c['sha256'])
  C['coherent_manifest_raw_score_match']+=1;C['coherent_'+grp]+=1
(P/'LOCAL_SCORE_INPUT.tsv').write_text(''.join('\t'.join(row)+'\n'for row in local_scores))
print(json.dumps({'scope':'ACTUAL_RETAINED_TERMINAL_PASS_A_NUMERICAL_RECEIPTS_NOT_FULL_FAMILY','receipts':len(records),'counts':dict(C),'rank_occurrences_by_lane_and_build':dict(lane_counts),'selected_lane_maxima_by_lane_and_build':dict(maxcnt),'unique_A_seal_digests':len(seal_ids),'distinct_coherent_local_score_surfaces':len(coh_ids),'numeric_maximum_manifest_sha256':H(json.dumps(manifest,separators=(',',':')).encode()),'full_family_certified':False,'FAP':None,'FPP':None,'NFPP':None,'protected_data_accessed':False,'photometry_accessed':False},indent=2,sort_keys=True))
