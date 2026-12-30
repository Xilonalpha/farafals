import ast,pathlib,zipfile,hashlib,json,collections,re,struct,math
P=pathlib.Path(__file__).parent;R=P.parent;H=lambda b:hashlib.sha256(b).hexdigest()
prior=ast.parse((R/'terminal-history-binding/verify.py').read_text())
archives=next(ast.literal_eval(a.value)for a in prior.body if isinstance(a,ast.Assign)and any(isinstance(t,ast.Name)and t.id=='ARCHIVES'for t in a.targets))
policy=json.loads((P/'EXACT_POLICY.json').read_text());builds={x['sha']for x in policy};assert len(builds)==3
assert len({x['repeat']for x in policy})==len({x['required']for x in policy})==len({x['pass']for x in policy})==1
records={};raws={}
for f,h in archives.items():
 p=R/f;assert H(p.read_bytes())==h
 with zipfile.ZipFile(p)as z:
  for n in z.namelist():
   if n.endswith('.json'):
    b=z.read(n);s=H(b)
    if n.endswith('terminal-receipt.json'):records.setdefault(s,json.loads(b))
    else:raws.setdefault(s,json.loads(b))
assert len(records)==8
def bits(x):return struct.pack('>d',float(x))
def validint(x):return type(x)is int and x>=0
counts=collections.Counter();status=collections.defaultdict(collections.Counter);groups=collections.defaultdict(list);kotlin=[];top=collections.Counter()
for rh,r in sorted(records.items()):
 build=(r.get('receiptWriterBuild')or{}).get('source_exact_git_commit')
 grp='exact_build'if build in builds else'HOST_ONLY';assert grp=='exact_build'or build is None
 revs={x['sha256']:raws[x['sha256']]for x in r['terminalFamilyEndpoint']['linkedReviewVerification']}
 common=[q for q in revs.values()if(q.get('diagnostic')or{}).get('scope')=='SHADOW_ALTERNATES_NO_PROMOTION'];assert len(common)==1
 d=common[0]['diagnostic'];p=d['pass'];assert p==r['analysisLaneTrace']['declaredPasses']
 for lane,rs,e in [('ASTROPY',d['astropyBls']['trialOutcomes'],d['astropyBls']['discoveryScoreEvidence']),('ALTERNATE',d['alternateRankOutcomes'],d['alternateDiscoveryScoreEvidence'])]:
  winner=max(rs,key=lambda a:(a['discoveryScore']['rawScore'],-a['rank']))['rank']
  for a in rs:
   assert H(a['aSealPayload'].encode())==a['aSealSha256'];seal=json.loads(a['aSealPayload']);s=a['discoveryScore'];assert seal['row']==s and s['usesHoldoutFlux']is False
   g=s['geometry'];b=a['box'];native=lane=='ASTROPY'
   for x,y in [('periodDays','periodDays'if native else'trialPeriodDays'),('epochBtjd','epochBtjd'),('durationHours','durationHours'),('relativeDepth'if native else'depthPpm','relativeDepth'if native else'depthPpm')]:assert bits(g[x])==bits(b[y])
   if native:
    for x in ('conditionalDepthError','logLikelihood','conditionalSnr'):assert bits(g[x])==bits(b[x])
   assert a['outcome']=='BOX_TESTED'and a['holdoutEvaluation']=='RETURNED_FIXED_A_BOX'
   st=b['fixedBStatus'if native else'holdoutStatus'];covered=b['coveredB'if native else'holdoutCovered'];supported=b['supportedB'if native else'holdoutSupported'];control=b['controlB'if native else'holdoutControlHits'];complete=b['B_controlCoverage'if native else'hasControlCoverage'];cs=b['B_phaseControls']
   assert all(map(validint,(covered,supported,control)))and supported<=covered and type(complete)is bool and len(cs)in(0,3)
   assert all(c['percent']==(i+1)*25 and validint(c['covered'])and validint(c['hits'])and c['hits']<=c['covered']for i,c in enumerate(cs))
   assert control==max((c['hits']for c in cs),default=0)and complete==(len(cs)==3 and all(c['covered']>0 for c in cs))
   if st in ('INVALID_PREDICTION','NO_COVERAGE'):ok=covered==supported==control==0 and not cs
   elif st=='CONTROL_ALERT':ok=covered>0 and control>0
   elif st=='CONTROL_UNCOVERED':ok=covered>0 and control==0 and not complete
   elif st=='NOT_RECOVERED':ok=covered>0 and supported==0 and control==0 and complete
   elif st=='PARTIAL':ok=0<supported<covered and control==0 and complete
   elif st=='ONE_EVENT':ok=covered==supported==1 and control==0 and complete
   elif st=='REPEATED':ok=supported>=2 and supported==covered and control==0 and complete
   else:ok=False
   assert ok,(st,covered,supported,control,complete)
   mA=b['A_morphologyPass'];mB=b['B_morphologyPass'];assert type(mA)is type(mB)is bool
   repeat=st=='REPEATED'and covered>=(3 if p==1 else 4)and supported==covered and complete and control==0
   joint=repeat and mA and mB
   group=grp+'/'+lane;status[group][st]+=1;counts['rank_occurrences']+=1;counts['exact_fixed_A_geometry_match']+=1;counts['B_phase_count_consistency']+=1
   counts['repeat_'+group]+=repeat;counts['repeat_and_both_morphology_'+group]+=joint
   v=(st,covered,supported,control,complete,tuple((c['percent'],c['covered'],c['hits'])for c in cs),mA,mB)
   key=(a['aSealSha256'],e['validationSeriesIdentitySha256'],p,lane);groups[key].append((grp,v,repeat,joint))
   if a['rank']==winner:
    top['A_top_'+group]+=1;top['A_top_repeat_'+group]+=repeat;top['A_top_repeat_and_both_morphology_'+group]+=joint
   kotlin.append((p,st,covered,supported,complete,control,mA,mB,repeat,joint))
assert counts['rank_occurrences']==312
conflicts=[v for v in groups.values()if len({w[1]for w in v})!=1]
unique=collections.Counter();unique_status=collections.defaultdict(collections.Counter);control_patterns=collections.defaultdict(collections.Counter);control_vs_primary=collections.defaultdict(collections.Counter)
for key,v in groups.items():
 if len({w[1]for w in v})!=1:continue
 # count repeated identical result once, preserving existence of an exact-build instance.
 b=v[0];tag='has_exact_build'if any(w[0]=='exact_build'for w in v)else'host_only'
 unique_status[key[-1]][b[1][0]]+=1
 if b[1][0]=='CONTROL_ALERT':
  phases=','.join(str(q[0])for q in b[1][5]if q[2]>0);control_patterns[key[-1]][phases]+=1
  control_vs_primary[key[-1]]['control_hits_ge_primary_supported' if b[1][3]>=b[1][2] else 'control_hits_lt_primary_supported']+=1
 unique['groups_'+tag]+=1;unique['repeat_'+tag]+=b[2];unique['repeat_and_both_morphology_'+tag]+=b[3]
(P/'LOCAL_B_GATE_INPUT.tsv').write_text(''.join('\t'.join(str(v).lower()if type(v)is bool else str(v)for v in x)+'\n'for x in kotlin))
print(json.dumps({'scope':'OBSERVED_FIXED_A_B_GATE_COUNTS_NOT_FAP_OR_CONTINUOUS_SCORE','counts':dict(counts),'status_counts':{k:dict(v)for k,v in sorted(status.items())},'A_only_top_rank_gate_counts':dict(top),'distinct_exact_A_seal_B_series_pass_lane_keys':len(groups),'conflicting_repeated_B_vectors':len(conflicts),'unique_nonconflicting_counts':dict(unique),'unique_status_counts_by_lane':{k:dict(v)for k,v in sorted(unique_status.items())},'unique_control_alert_phase_patterns':{k:dict(v)for k,v in sorted(control_patterns.items())},'unique_control_alert_strongest_vs_primary_counts':{k:dict(v)for k,v in sorted(control_vs_primary.items())},'continuous_B_uncensored_terminal_stat_recovered':False,'FAP':None,'FPP':None,'NFPP':None,'protected_data_accessed':False,'photometry_accessed':False},indent=2,sort_keys=True))
