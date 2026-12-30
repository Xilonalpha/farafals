import ast,pathlib,zipfile,hashlib,json,collections,re
P=pathlib.Path(__file__).parent;R=P.parent;H=lambda b:hashlib.sha256(b).hexdigest()
prior=ast.parse((R/'terminal-history-binding/verify.py').read_text())
archives=next(ast.literal_eval(a.value)for a in prior.body if isinstance(a,ast.Assign)and any(isinstance(t,ast.Name)and t.id=='ARCHIVES'for t in a.targets))
records={};raws={}
for f,h in archives.items():
 p=R/f;assert H(p.read_bytes())==h
 with zipfile.ZipFile(p)as z:
  for n in z.namelist():
   if n.endswith('.json'):
    b=z.read(n);s=H(b)
    if n.endswith('terminal-receipt.json'):records.setdefault(s,json.loads(b))
    else:raws.setdefault(s,b)
assert len(records)==8
def keys(rows):
 if not isinstance(rows,list):return None
 if not all(isinstance(p,dict)and isinstance(p.get('filename'),str)and p['filename']and isinstance(p.get('sha256'),str)and re.fullmatch('[0-9a-f]{64}',p['sha256'])for p in rows):return None
 k={(p['filename'],p['sha256'])for p in rows}
 return k if len(k)==len(rows)else None
counts=collections.Counter();kinds=collections.Counter();status=collections.Counter();reason=collections.Counter();manifest=[];build_by_status=collections.Counter();host_states=collections.Counter()
for rh,r in sorted(records.items()):
 e=r['terminalFamilyEndpoint'];refs=r['unpromotedEvidenceSha256'];ls=e['linkedReviewVerification'];assert refs==[x['sha256']for x in ls]
 by={k:keys([p for p in r['verifiedProducts']if p['lane']==k])for k in ('FITS_A','FITS_B')}
 for x in ls:
  counts['linked_rows']+=1;h=x['sha256'];b=raws.get(h);recorded=x['status'];status[recorded]+=1
  if b is None:reason['missing_bytes']+=1;continue
  assert H(b)==h;counts['exact_raw_bytes_match']+=1;q=json.loads(b);diag=q.get('diagnostic')or{};schema=q.get('schema');lane=q.get('reviewLane');kinds[str(lane)]+=1
  scope=(type(q.get('tic'))is int and type(r.get('tic'))is int and q['tic']==r['tic']and all(q.get(k)==r.get(k)for k in ('campaign','inputIdentity','inputIdentitySha256'))and H(r['inputIdentity'].encode())==r['inputIdentitySha256'])
  rb=(r.get('receiptWriterBuild')or{}).get('source_exact_git_commit');qb=(q.get('receiptWriterBuild')or{}).get('source_exact_git_commit');build=isinstance(rb,str)and re.fullmatch('[0-9a-f]{40}',rb)and rb==qb
  a=keys(q.get('discoveryProducts',diag.get('discoveryProducts')));d=keys(q.get('validationProducts',diag.get('validationProducts')));products=a is not None and d is not None and a==by['FITS_A']and d==by['FITS_B']
  build_by_status[recorded+'/'+('EXACT_MATCH' if build else 'UNVERIFIED')]+=1
  if not build:host_states[str((r.get('receiptWriterBuild')or{}).get('source_git_state'))+'/'+str((q.get('receiptWriterBuild')or{}).get('source_git_state'))]+=1
  counts['target_and_input_match']+=bool(scope);counts['exact_source_build_match']+=bool(build);counts['A_B_product_scope_match']+=bool(products)
  counts['recorded_lane_and_outcome_match']+=x.get('reviewLane')==lane and x.get('reviewOutcome')==diag.get('status')
  expected='REVIEW_TARGET_OR_INPUT_SCOPE_MISMATCH'if not scope else 'REVIEW_SOURCE_BUILD_UNVERIFIED'if not build else 'REVIEW_PRODUCT_SCOPE_UNVERIFIED'if not products else 'CONTENT_AND_OPERATING_SCOPE_MATCHED_NOT_SCIENTIFIC_COMPLETENESS'
  # PREHISTORY's candidate-specific proof remains separate; compare base scope and explicit metadata only.
  if recorded==expected:counts['base_status_matches_recorded']+=1
  else:reason['base_status_differs_'+recorded]+=1
  if 'explicitReviewPass'in x:
   counts['explicit_pass_rows']+=1
   ok=type(q.get('reviewPass'))is int and q['reviewPass']>0 and q['reviewPass']==x['explicitReviewPass']and q.get('seedPair')==r.get('seedPair')and q.get('analysisRevision')==r['selectedPlan']['operationalRosterIdentity'].get('analysisRevision')
   counts['explicit_pass_seed_revision_match']+=bool(ok)
   if 'reviewScope'in x:counts['explicit_scope_rows']+=1;counts['explicit_scope_match']+=x['reviewScope']==diag.get('scope')
  manifest.append((rh,h,expected))
print(json.dumps({'scope':'RAW_LINKED_REVIEW_BYTE_AND_OPERATING_SCOPE_AUDIT_NOT_SCIENTIFIC_COMPLETENESS','counts':dict(counts),'raw_JSON_members_distinct':len(raws),'recorded_status':dict(status),'recorded_status_by_independent_build_verification':dict(build_by_status),'unverified_build_writer_states':dict(host_states),'review_lanes':dict(kinds),'unresolved':dict(reason),'binding_manifest_sha256':H(json.dumps(manifest,separators=(',',':')).encode()),'full_family_certified':False,'protected_data_accessed':False,'photometry_accessed':False,'FAP':None,'FPP':None,'NFPP':None},indent=2,sort_keys=True))
