"""Reconstruct legacy Android product-binding bytes and closure from pinned PUBLIC records.
No new photometry, protected targets, worker run, or calibration. Do not repair input."""
import hashlib,json, pathlib,zipfile,sys
D=json.JSONDecoder()
def sha(b):return hashlib.sha256(b).hexdigest()
ARCHIVES={
'public-terminal-259377017-52355857752.zip':'4bf4a64596436808c388661d3135554506e96690c2e037f8b955f7fdbf933675',
'public-terminal-231717326-52347294161.zip':'cec3f599f28d527463127e935f89907997e77f823d65b83a046ec22ea2673a32',
'exact-app-cumulative-replay/new.zip':'723c99ba0769ed1339a648472335999b550783b6f26a593fff28cb3c057d0d18',
'actual-app-success.zip':'b7f964e89a220db0db220a22074fbc90fb9bee8978fc4dbda71a700210a3b551',
'exact-app-residual-success.zip':'44c80870a5fd78a5dc51c625227742ae1be07ba5868339d0a071fa4f8ff882e0',
'prehistory-custody/public-prehistory-s97s98.zip':'12c0b6ef55e3a45e6d9581e5b0b7ccce56701c2449223329a2a5608e453ec0c2',
'terminal-white-information/public-terminal-15363900-52339825259.zip':'ddcd6f75f05e114c78991cdb1cd545d1cda28064e8357da5635b3adeed32c322'}
def skip(s,i):
 while i<len(s) and s[i] in ' \t\r\n':i+=1
 return i
def members(s):
 i=skip(s,0); assert s[i]=='{';i=skip(s,i+1);out={}
 while s[i]!='}':
  k,j=D.raw_decode(s,i);assert isinstance(k,str) and k not in out
  i=skip(s,j);assert s[i]==':';i=skip(s,i+1)
  _,j=D.raw_decode(s,i);out[k]=s[i:j];i=skip(s,j)
  if s[i]=='}':break
  assert s[i]==',';i=skip(s,i+1)
 assert skip(s,i+1)==len(s)
 return out
def array(s):
 i=skip(s,0);assert s[i]=='[';i=skip(s,i+1);out=[]
 while s[i]!=']':
  _,j=D.raw_decode(s,i);out.append(s[i:j]);i=skip(s,j)
  if s[i]==']':break
  assert s[i]==',';i=skip(s,i+1)
 assert skip(s,i+1)==len(s)
 return out
def binding(s,r):
 rows=array(members(s)['verifiedProducts'])
 by={(x['lane'],x['filename']):members(raw) for raw,x in zip(rows,r['verifiedProducts'],strict=True)}
 plan=r['selectedPlan'];expected=[('FITS_A',n) for n in plan['discoveryFiles']]+[('FITS_B',n) for n in plan['validationFiles']]
 assert len(by)==len(rows)==len(expected) and set(by)==set(expected)
 keys=['lane','filename','sha256','sector','retainedCadences','photometricProvenance']
 # Original token slices preserve exact nested property order and Android
 # escaping, without reserializing via Python or assuming canonical JSON.
 raw='['+','.join('{'+','.join(json.dumps(k)+':'+by[pair][k] for k in keys)+'}' for pair in expected)+']'
 decoded=json.loads(raw);assert len(decoded)==len(expected)
 for x,pair in zip(decoded,expected,strict=True):
  assert (x['lane'],x['filename'])==pair
  assert x['sector']>0 and x['retainedCadences']>0 and len(x['sha256'])==64
  assert x['photometricProvenance']['requestedArchiveMission']=='TESS'
 return sha(raw.encode()),sha(json.dumps(decoded,separators=(',',':'),ensure_ascii=False).encode()),len(decoded)
UNRESOLVED=set('NOT_REACHED_OR_POLICY_UNRESOLVED NOT_VISITED_BEFORE_PASS_BRANCH_END STARTED_OUTCOME_UNRESOLVED PENDING_REVIEW PENDING_GRID BLOCKED_GRID GRID_RETURNED_INCOMPLETE PREPARATION_UNAVAILABLE NO_REQUESTED_RANKS GRID_NOT_COMPLETE UNREPRESENTABLE_REVIEW_GRID NO_ELIGIBLE_WINDOW NO_ESTIMABLE_NOMINATION NO_VALID_FIXED_B_GEOMETRY'.split())
INCOMPLETE=set('STARTED_OUTCOME_UNRESOLVED PENDING_REVIEW PENDING_GRID BLOCKED_GRID GRID_RETURNED_INCOMPLETE PREPARATION_UNAVAILABLE GRID_NOT_COMPLETE UNREPRESENTABLE_REVIEW_GRID NO_ELIGIBLE_WINDOW'.split())
UNAVAILABLE=set('RESIDUAL_INSUFFICIENT RESIDUAL_SPLIT_FAILED OVERLAPPING B_NO_COVERAGE B_INVALID_PREDICTION B_CONTROL_UNCOVERED FITS_INVALID FITS_UNVERIFIED FITS_TOO_FEW CAMPAIGN_UNVERIFIED'.split())
def closure(r,e):
 reasons=[];add=reasons.append
 terminal=r['event'] in ('WORKER_RETURNED_PRECOMMIT','CURSOR_COMMITTED')
 d=r['workerScientificDecision']
 excluded=d=='hunter1|CAMPAIGN_OUT_OF_SCOPE'
 if not terminal:add('WORKER_NOT_TERMINAL')
 if r.get('pendingGrid') is not None:add('PENDING_GRID_OR_REVIEW')
 if excluded:add('CAMPAIGN_POLICY_OUT_OF_SCOPE')
 if r['campaign']=='SINGLE_DIP_REVIEW':add('MONO_SCREEN_NOT_PERIODIC_SCORE_FAMILY')
 if sha(r['inputIdentity'].encode())!=r['inputIdentitySha256']:add('TARGET_INPUT_IDENTITY_DIGEST_MISMATCH')
 if e['selectedProductBindingSha256'] is None:add(e['productBindingStatus'])
 g=r.get('observedBlsGridScoreEvidence') or {}
 if g.get('missingOrInvalidGridScoreReceiptCount',-1)!=0:add('MISSING_OR_INVALID_GRID_STATISTIC')
 if g.get('conflictingScoredGridInputCount',-1)!=0:add('UNRESOLVED_CONFLICTING_GRID_IDENTITIES')
 if g.get('uniqueFiniteScoredGridInputCount',0)==0:add('NO_FINITE_COMPLETED_PERIODIC_GRID')
 t=r['analysisLaneTrace'];rows=t['lanes'];tr=t['transitions']
 if not tr or any(x.get('ordinal')!=i+1 for i,x in enumerate(tr)):add('MISSING_OR_INVALID_ATTEMPT_TRANSITION_HISTORY')
 u=[x for x in rows if x['status'] in UNRESOLVED]
 if u:add('REQUIRED_OR_CONDITIONAL_LANES_UNRESOLVED')
 if any(x['status']!='CONTENT_AND_OPERATING_SCOPE_MATCHED_NOT_SCIENTIFIC_COMPLETENESS' for x in e['linkedReviewVerification']):add('LINKED_REVIEW_CONTENT_OR_PROVENANCE_UNRESOLVED')
 if any(x['status']=='REVIEW_RECEIPTS_RETAINED' for x in rows):add('LINKED_REVIEW_COMPLETENESS_AND_COMPARABLE_SCORE_NOT_CERTIFIED')
 if e.get('adaptivePlan') is not None:add('ADAPTIVE_METADATA_SCOPE_NOT_COMPLETE_SEARCH_FAMILY')
 if d in {'hunter1|'+v for v in UNAVAILABLE} or d.startswith('hunter1|FITS_GONE|'):add('SCIENTIFIC_INPUT_OR_COVERAGE_UNAVAILABLE')
 add('OPERATIONAL_ROSTER_NOT_FROZEN_CALIBRATION_FRAME');add('NO_APPROVED_HOMOGENEOUS_UNCENSORED_FULL_FAMILY_STATISTIC')
 incomplete=not terminal or e['selectedProductBindingSha256'] is None or any(x['status'] in INCOMPLETE for x in u) or 'SCIENTIFIC_INPUT_OR_COVERAGE_UNAVAILABLE' in reasons or 'PENDING_GRID_OR_REVIEW' in reasons
 return ('OUT_OF_SCOPE' if excluded else 'INCOMPLETE' if incomplete else 'UNRESOLVED'),reasons,u
root=pathlib.Path(sys.argv[1]);out=[];seen=set()
for name,expected in ARCHIVES.items():
 p=root/name;assert sha(p.read_bytes())==expected
 with zipfile.ZipFile(p) as z:
  assert z.testzip() is None
  for n in sorted(z.namelist()):
   if not n.endswith('terminal-receipt.json'):continue
   b=z.read(n);h=sha(b);s=b.decode();r=json.loads(s);e=r['terminalFamilyEndpoint']
   if h in seen:continue
   seen.add(h)
   v,unescaped,nprod=binding(s,r)
   status,reasons,u=closure(r,e)
   assert e['completeFamilyMaximum'] is None and not e['calibrationEligible']
   out.append(dict(archive_sha256=expected,receipt_sha256=h,product_count=nprod,archived_product_binding_matches=v==e['selectedProductBindingSha256'],plain_json_reserialization_matches=unescaped==e['selectedProductBindingSha256'],status_matches=status==e['status'],reasons_match=reasons==e['reasons'],unresolved_lanes_match=u==e['unresolvedLanes'],stored_status=e['status'],computed_status=status,stored_reasons=e['reasons'],computed_reasons=reasons,trace_lanes=len(r['analysisLaneTrace']['lanes']),transitions=len(r['analysisLaneTrace']['transitions'])))
print(json.dumps({'scope':'HISTORICAL_RECEIPT_BYTES_AND_TRACE_CLOSURE_NOT_REVIEW_RAW_VERIFICATION_NOT_FAP','archives':len(ARCHIVES),'unique_receipts':len(out),'records':out},indent=2,sort_keys=True))
