"""Research-only diagonal WLS algebra on actual, byte-pinned A rank receipts."""
import json,decimal,math,statistics,zipfile,hashlib,pathlib
P=pathlib.Path(__file__).parent;H=lambda b:hashlib.sha256(b).hexdigest();plan=json.loads((P/'PLAN.json').read_bytes());p=P/'public-terminal-worker-52810766364.zip';assert H(p.read_bytes())==plan['artifact']['sha256']
decimal.getcontext().prec=80; D=decimal.Decimal; df=D.from_float
def infer(g):
 d,e,L,z=[g[k]for k in ('relativeDepth','conditionalDepthError','logLikelihood','conditionalSnr')]
 assert d>0 and e>0 and L>0 and z==d/e
 win=2*L/d**2; wout=1/(e**2-1/win); assert wout>0
 dw=2*df(L)/(df(d)**2); do=1/(df(e)**2-1/dw); assert do>0
 return win+wout,dw+do, win/(win+wout)
def summarize(v):return {'n':len(v),'min':min(v),'median':statistics.median(v),'max':max(v)}
out=[]
with zipfile.ZipFile(p)as z:
 for n in z.namelist():
  if '/reviews/' not in n:continue
  b=z.read(n);assert H(b)==pathlib.Path(n).stem;r=json.loads(b);g=r['diagnostic']
  if not r.get('searchTermination') or 'astropyBls' not in g:continue
  a=g['astropyBls']['trialOutcomes']; k=g['alternateRankOutcomes']
  for x in a+k:
   d=x['discoveryScore'];assert d['weightingMode']=='WEIGHTED_FLUX_ERR' and d['usesHoldoutFlux'] is False
   assert H(x['aSealPayload'].encode())==x['aSealSha256'] and json.loads(x['aSealPayload'])['row']==d
  ws=[infer(x['discoveryScore']['geometry'])for x in a]; w=statistics.median([v[0]for v in ws]); wd=statistics.median([v[1]for v in ws])
  exact_errors=[abs(v[0]-float(v[1]))/float(v[1]) for v in ws]
  f=[v[2]for v in ws]
  kz=[x['discoveryScore']['rawScore']*math.sqrt(w) for x in k]
  kz_d=[float(df(x['discoveryScore']['rawScore'])*wd.sqrt()) for x in k]
  assert all(math.isfinite(x)and x>0 for x in kz)
  matches=[]
  for x in a:
   u=x['discoveryScore']['geometry']; q=[y for y in k if y['trialPeriodDays']==x['trialPeriodDays']]
   if q:matches.append(q[0]['discoveryScore']['rawScore']*math.sqrt(w)/u['conditionalSnr'])
  out.append({'scope':r['campaign'],'native_rank_count':len(a),'alternate_rank_count':len(k),'native_inferred_total_inverse_variance':summarize([v[0]for v in ws]),'native_total_weight_relative_spread':(max(v[0]for v in ws)-min(v[0]for v in ws))/w,'inferred_in_weight_fraction':summarize(f),'weight_float_vs_exact_decimal_relative_error_max':max(exact_errors),'kotlin_conditional_z_decimal_relative_error_max':max(abs(x-y)/y for x,y in zip(kz,kz_d)),'exact_common_period_count':len(matches),'common_period_kotlin_to_native_z_ratios':matches,'native_max_conditional_z_on_its_selected_ranks':max(x['discoveryScore']['geometry']['conditionalSnr']for x in a),'kotlin_max_inferred_conditional_z_on_its_selected_ranks':max(kz),'whole_family_score':None,'raw_weights_independent_readback':False})
assert len(out)==2
print(json.dumps({'plan_sha256':H((P/'SCORE_BRIDGE_PLAN.json').read_bytes()),'source_artifact_sha256':plan['artifact']['sha256'],'records':out,'FAP':None,'FPP':None,'NFPP':None,'no_B_optimization':True,'protected_access':False,'not_calibration':True},indent=2,sort_keys=True))
