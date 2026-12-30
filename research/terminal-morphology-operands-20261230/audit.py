import ast,collections as C,hashlib,json,math,pathlib,struct,zipfile,bisect
import numpy as np
P=pathlib.Path(__file__).resolve().parent;Q=P.parent;R=Q.parent
H=lambda b:hashlib.sha256(b).hexdigest()
prior=(Q/'verify_b_actual.py').read_bytes();assert H(prior)=='0b6fd98de472f2c1b68901033c30cfce4cc34f354cdedc5ca80072c84e690962'
rawsrc=(R/'source-restore/audit_raw.py').read_bytes();oldplan=json.loads((Q/'B_ACTUAL_PLAN.json').read_bytes());assert H(rawsrc)==oldplan['prior_raw_source_sha256']
exec(compile(ast.Module(body=[x for x in ast.parse(rawsrc).body if isinstance(x,ast.FunctionDef)],type_ignores=[]),'raw_functions','exec'),globals())
exec(compile(ast.Module(body=[x for x in ast.parse(prior).body if isinstance(x,ast.FunctionDef) and x.name in ('sb','bits','utf','identity','canonical','stripcontrast','walk','collect')],type_ignores=[]),'receipt_functions','exec'),globals())
rawplan=json.loads((R/'source-restore/PLAN.json').read_bytes());archive=Q/'public-terminal-worker-52846231023.zip';assert H(archive.read_bytes())==oldplan['new_artifact_sha256']
assert H((P/'PLAN.json').read_bytes())=='d57e6f70f8bfc795591a45153795f75371a89375771be55ea1712588a1973428'
def sumd(xs):
 s=0.
 for x in xs:s+=x
 return s
def avg(xs):
 xs=list(xs);return sumd(xs)/len(xs)
def rawbits(x):return None if x is None else bits(x)
def reconstruct(rows,p,epoch,hours):
 half=hours/(48*p);seen=set();ordered=[]
 for t,y,e in rows:
  if t not in seen:seen.add(t);ordered.append((t,y,e))
 ordered.sort();prim=C.OrderedDict();sec=C.OrderedDict();out=[]
 for r in ordered:
  cy=(r[0]-epoch)/p;k=math.floor(cy+.5);j=math.floor(cy);ph=cy-k;sp=cy-j-.5
  if -half<=ph<half:prim.setdefault(k,[]).append(r)
  elif -half<=sp<half:sec.setdefault(j,[]).append(r)
  else:out.append(r)
 base=avg(x[1]for x in out);ref=1.+base;var=sumd((x[1]-base)*(x[1]-base)for x in out)/(len(out)-1)
 gaps=sorted(y[0]-x[0]for x,y in zip(ordered,ordered[1:]));cad=gaps[len(gaps)//2];cross=power=0.;adj=0
 for a,c in zip(out,out[1:]):
  if c[0]-a[0]>1.5*cad:continue
  x=a[1]-base;y=c[1]-base;cross+=2.*x*y;power+=x*x+y*y;adj+=1
 rho=min(.9,max(0.,cross/power)) if power>0 else 0.;infl=(1.+rho)/(1.-rho)
 def mv(rows):return sumd(max(var,e*e)for _,_,e in rows)*infl/len(rows)/len(rows)
 def estimate(groups):
  groups=list(groups);ev=[x for x in groups if len(x)>=2];r={'groups':len(groups),'rows':sum(map(len,groups)),'eligibleEvents':len(ev),'eligibleRows':sum(map(len,ev))}
  if len(ev)<2:return {**r,'averageBits':None,'scatterBits':None,'propagatedBits':None,'dropBits':None,'error2Bits':None,'estimable':False},None
  means=[avg(x[1]for x in rows)for rows in ev];a=avg(means);scatter=sumd((m-a)*(m-a)for m in means)/(len(ev)-1)/len(ev);prop=sumd(mv(x)for x in ev)/len(ev)/len(ev);error2=max(scatter,prop);drop=base-a;ok=math.isfinite(a) and math.isfinite(error2) and error2>0
  return {**r,'averageBits':rawbits(a),'scatterBits':rawbits(scatter),'propagatedBits':rawbits(prop),'dropBits':rawbits(drop),'error2Bits':rawbits(error2),'estimable':ok},(drop,error2) if ok else None
 odd,O=estimate([v for k,v in prim.items()if k%2!=0]);even,E=estimate([v for k,v in prim.items()if k%2==0]);secondary,S=estimate(sec.values())
 def ppm(x):
  if x is None:return None
  z=max(x[0],0.)/ref*1e6
  return z if math.isfinite(z) and z<1e6 else None
 od,ed,sd=map(ppm,(O,E,S));oe=abs(O[0]-E[0])/math.sqrt(O[1]+E[1])if O is not None and E is not None and od is not None and ed is not None else None
 omv=mv(out) if S is not None and sd is not None else None
 snr=max(S[0],0.)/math.sqrt(S[1]+omv) if S is not None and sd is not None and omv is not None else None
 se=math.sqrt(S[1]+omv)/ref*1e6 if S is not None and sd is not None and omv is not None else None
 if se is not None and (not math.isfinite(se) or se<=0):se=None
 veto=oe is not None and math.isfinite(oe) and 0<=oe<=3 and snr is not None and math.isfinite(snr) and snr<3
 return {'status':'PARTITION_AND_ESTIMATES_RETURNED','inputRows':len(rows),'orderedRows':len(ordered),'primaryRows':sum(map(len,prim.values())),'secondaryRows':sum(map(len,sec.values())),'outsideRows':len(out),'baselineBits':rawbits(base),'referenceBits':rawbits(ref),'varianceBits':rawbits(var),'cadenceBits':rawbits(cad),'crossBits':rawbits(cross),'powerBits':rawbits(power),'adjacentPairs':adj,'rhoBits':rawbits(rho),'inflationBits':rawbits(infl),'outsideMeanVarianceBits':rawbits(omv),'odd':odd,'even':even,'secondary':secondary,'oddDepthPpmBits':rawbits(od),'evenDepthPpmBits':rawbits(ed),'oddEvenSigmaDiffBits':rawbits(oe),'secondaryDepthPpmBits':rawbits(sd),'secondarySnrBits':rawbits(snr),'secondaryErrorPpmBits':rawbits(se),'vetoPass':veto}
def reason(g):
 oe=sb(g['oddEvenSigmaDiffBits'])if g['oddEvenSigmaDiffBits'] is not None else None
 sn=sb(g['secondarySnrBits'])if g['secondarySnrBits'] is not None else None
 missing=oe is None or sn is None or not math.isfinite(oe) or not math.isfinite(sn)
 breach=(oe is not None and math.isfinite(oe) and oe>3) or (sn is not None and math.isfinite(sn) and sn>=3)
 expected=not missing and not breach and oe>=0
 assert expected==g['vetoPass']
 return 'PASS' if expected else 'BOTH_MEASURED_BREACH_AND_UNAVAILABLE' if missing and breach else 'MEASURED_BREACH_ONLY' if breach else 'UNAVAILABLE_ONLY'
def find_morph(v,out):
 if isinstance(v,dict):
  if v.get('scope')=='ACTUAL_MORPHOLOGY_OPERANDS_NOT_FAP':out[canonical(v)]=v
  for k,x in v.items():find_morph(json.loads(x)if k=='candidateRawJson'and isinstance(x,str)else x,out)
 elif isinstance(v,list):
  for x in v:find_morph(x,out)
counts=C.defaultdict(C.Counter);rankpairs=C.Counter();mismatch=C.Counter();unbound=C.Counter();total=0
with zipfile.ZipFile(archive)as z:
 for aid,sha in rawplan['original_public_artifacts'].items():
  ap=R/'source-restore'/f'artifact-{aid}.zip';assert H(ap.read_bytes())==sha
  tic='231717326'if aid=='18071918422'else '259377017';prefix=f'terminal-output/{tic}/custody/'
  tr=json.loads(z.read(prefix+'terminal-receipt.json')); inputs={}
  with zipfile.ZipFile(ap)as orig:
   for product in tr['verifiedProducts']:
    bb=orig.read('terminal-output/custody/fits/'+product['sha256']+'.fits');assert H(bb)==product['sha256']
    ph,h,pts=read_a(bb);assert ph['TICID']==tic and int(ph['SECTOR'])==product['sector'] and len(pts)==product['rawCadences']
    rows=flatten(pts,product['photometricProvenance']['samplingPolicy']=='NATIVE_TIMESTAMPS');assert len(rows)==product['retainedCadences'];inputs[product['lane'],1]=rows
  masks=[x['detail']['maskResearchEvidence']['maskSequence']for x in tr['analysisLaneTrace']['lanes']if 'maskResearchEvidence'in x.get('detail',{})]
  if masks:
   for lane in ('FITS_A','FITS_B'):inputs[lane,2]=mask_rows(inputs[lane,1],masks[0])
  found={}
  for n in z.namelist():
   if n.startswith(prefix)and ('/reviews/'in n or n.endswith('terminal-receipt.json')):find_morph(json.loads(z.read(n)),found)
  for g in found.values():
   total+=1;route=g['route'];domain=f"HUNTER_MORPHOLOGY_RESEARCH_V1:{route}:{g['epochBits']}:{g['durationHoursBits']}";pp=sb(g['periodBits']);ep=sb(g['epochBits']);dd=sb(g['durationHoursBits'])
   matches=[(lane,n)for (lane,n),rows in inputs.items()if len(rows)==g['inputRows']for p0 in (1,2)if identity(domain,p0,pp,pp,1,rows)==g['inputSeriesSha256']]
   if len(matches)!=1:
    unbound[route]+=1;continue
   r=reconstruct(inputs[matches[0]],pp,ep,dd);diff=[k for k,v in r.items()if v!=g[k]]
   if diff:
    mismatch.update(diff)
    counts[route]['raw_bit_mismatch']+=1
    assert all(r[k]==g[k]for k in ('vetoPass','inputRows','orderedRows','primaryRows','secondaryRows','outsideRows'))
   else:counts[route]['raw_bit_exact']+=1
   counts[route][reason(g)]+=1
  _,ranks=collect(z,tic)
  for x in ranks.values():
   e=x['box']['morphologyResearchEvidence'];assert len(e)==2 and [g['route']for g in e]==['RANK_A','RANK_B']
   a,b=map(reason,e);assert e[0]['vetoPass']==x['box']['A_morphologyPass'] and e[1]['vetoPass']==x['box']['B_morphologyPass'];rankpairs[a+'__'+b]+=1
assert total==216 and sum(rankpairs.values())==92
print(json.dumps({'plan_sha256':H((P/'PLAN.json').read_bytes()),'artifact_sha256':H(archive.read_bytes()),'unique_receipts':total,'matched_exact_input_receipts':total-sum(unbound.values()),'source_unbound_receipts_by_route':dict(unbound),'raw_bit_mismatches_by_field':dict(mismatch),'bound_routes':{k:dict(v)for k,v in counts.items()},'sealed_rank_A_B_veto_pairs':dict(rankpairs),'FAP':None,'FPP':None,'NFPP':None,'calibrationEligible':False,'protected_access':False},sort_keys=True,indent=2))
