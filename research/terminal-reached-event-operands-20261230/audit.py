import ast,collections as C,hashlib,json,math,pathlib,struct,zipfile,bisect
import numpy as np
P=pathlib.Path(__file__).resolve().parent;Q=P.parent;R=Q.parent
H=lambda b:hashlib.sha256(b).hexdigest()
prior=(Q/'verify_b_actual.py').read_bytes();assert H(prior)=='0b6fd98de472f2c1b68901033c30cfce4cc34f354cdedc5ca80072c84e690962'
rawsrc=(R/'source-restore/audit_raw.py').read_bytes();oldplan=json.loads((Q/'B_ACTUAL_PLAN.json').read_bytes());assert H(rawsrc)==oldplan['prior_raw_source_sha256']
exec(compile(ast.Module(body=[x for x in ast.parse(rawsrc).body if isinstance(x,ast.FunctionDef)],type_ignores=[]),'raw_functions','exec'),globals())
exec(compile(ast.Module(body=[x for x in ast.parse(prior).body if isinstance(x,ast.FunctionDef) and x.name in ('sb','bits','utf','identity','canonical','stripcontrast','walk','collect')],type_ignores=[]),'receipt_functions','exec'),globals())
rawplan=json.loads((R/'source-restore/PLAN.json').read_bytes());archive=Q/'public-terminal-worker-52846231023.zip';assert H(archive.read_bytes())==oldplan['new_artifact_sha256']
assert H((P/'PLAN.json').read_bytes())=='66910e618a98959120c666fb925c2b376c3162daeb6dd9419fa9d6facea03304'
def calc(rows,p,epoch,hours,depth,phase,receipt):
 center=epoch+p*(phase/100.0);half=hours/(48.0*p);outside=[];inside=C.OrderedDict();seen=set();it=set();ordered=[]
 for t,y,e in rows:
  if t in seen:continue
  seen.add(t);ordered.append((t,y,e));cyc=(t-center)/p;k=math.floor(cyc+.5);f=cyc-k
  if -half<=f<half:inside.setdefault(k,[]).append((t,y,e));it.add(t)
  else:outside.append(y)
 cnt=C.Counter();covered=sum(len(x)>=2 for x in inside.values()) if len(outside)>=5 else 0
 if receipt['status']=='UNAVAILABLE_NO_GATE_OPERANDS':
  cnt['unavailable']+=1
  assert receipt['gateCovered']==covered==0 and receipt['gateSupported']==0
  return cnt
 assert len(outside)>=5 and sum(map(len,inside.values()))>=2 and covered>0
 base=sorted(outside)[len(outside)//2];noise=1.4826*sorted(abs(x-base)for x in outside)[len(outside)//2];amp=depth*(1.0+base)
 ordered.sort();steps=sorted(b[0]-a[0]for a,b in zip(ordered,ordered[1:]));gap=steps[len(steps)//2]+steps[(len(steps)-1)//2]
 cross=power=0.;pairs=0
 for a,b in zip(ordered,ordered[1:]):
  if a[0] in it or b[0] in it or b[0]-a[0]>gap:continue
  x=min(4*noise,max(-4*noise,a[1]-base));y=min(4*noise,max(-4*noise,b[1]-base))
  cross+=2*x*y;power+=x*x+y*y;pairs+=1
 rho=min(1.,max(0.,cross/power)) if pairs>=20 and power>0 else 0.
 digest=hashlib.sha256();scores=[]
 for k,events in inside.items():
  hits=0;deficit=variance=0.
  for _,y,sigma in events:
   drop=base-y
   if drop>=max(2*sigma,.25*amp):hits+=1
   deficit+=drop;e=max(sigma,noise);variance+=e*e
  inflation=1.;corr=rho
  for lag in range(1,len(events)):inflation+=2.0*(1.0-lag/len(events))*corr;corr*=rho
  scale=math.sqrt(variance*inflation);hit_pass=hits>=2;score_pass=math.isfinite(deficit) and deficit>0 and deficit>=3.0*scale
  supported=hit_pass and score_pass
  digest.update(struct.pack('>iqii7d?',phase,k,len(events),hits,base,noise,amp,rho,deficit,variance,inflation,supported))
  if scale>0 and math.isfinite(scale) and math.isfinite(deficit):scores.append(deficit/scale)
  cnt['events']+=1
  if len(events)>=2:
   cnt['covered']+=1;cnt['supported']+=int(supported)
   cnt['supported' if supported else 'hit_only_failure' if not hit_pass and score_pass else 'deficit_only_failure' if hit_pass and not score_pass else 'both_fail']+=0 if supported else 1
  else:cnt['singleton']+=1
 assert cnt['events']==receipt['allEventsIncludingSingletons'] and cnt['covered']==receipt['gateCovered'] and cnt['supported']==receipt['gateSupported'] and len(scores)==receipt['finiteConditionalRatios']
 assert not scores or (abs(max(scores)-receipt['maxSignedDeficitOverConditionalScale'])<1e-10 and abs(min(scores)-receipt['minSignedDeficitOverConditionalScale'])<1e-10)
 cnt['phase_digest_exact' if digest.hexdigest()==receipt['operandsSha256'] else 'phase_digest_mismatch']+=1
 return cnt
out=[]
def evaluate(g,rows,depth,kind,status):
 c=g['researchDiagonalContrast'];p=sb(c['periodBits']);ep=sb(c['epochBits']);hours=sb(c['durationHoursBits'])
 assert len(rows)==c['rows'];phase={};res={}
 for r in g['phases']:
  n=r['percent'];m=calc(rows,p,ep,hours,depth,n,r);res[str(n)]=dict(m);phase[n]=m
 return {'kind':kind,'gate_status':status,'phases':res,'single_supported_control':sum(phase[n]['supported']for n in (25,50,75))==1,'any_control':any(phase[n]['supported']for n in (25,50,75))}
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
  for g in tr['completedGrids']:
   if g['band']!='STANDARD':continue
   sc=g['gridExecutionScope'];d=identity('HUNTER_FIXED_RANK_B_V1:'+g['spectrumIdentitySha256'],g['pass'],sb(sc['minimumPeriodBits']),sb(sc['maximumPeriodBits']),sc['requestedGridPoints'],inputs['FITS_B',g['pass']]);assert H(bytes.fromhex(d))==sc['validationSeriesIdentitySha256']
  gates,ranks=collect(z,tic)
  for seal,x in sorted(ranks.items()):
   g=x['box']['B_gateWindowEvidence'];c=g['researchDiagonalContrast'];s=json.loads(x['aSealPayload'])['row']['geometry'];assert c['periodBits']==bits(s['periodDays']) and c['epochBits']==bits(s['epochBtjd']) and c['durationHoursBits']==bits(s['durationHours'])
   opts=[k for k,a in inputs.items() if k[0]=='FITS_B' and len(a)==c['rows']];assert len(opts)==1
   b=x['box'];out.append(evaluate(g,inputs[opts[0]],(s['relativeDepth'] if 'relativeDepth'in s else s['depthPpm']/1e6),'sealed_B_rank',b.get('fixedBStatus',b.get('holdoutStatus'))))
  direct={canonical(stripcontrast(g)):g for g in gates if 'route'in g}
  for _,g in sorted(direct.items()):
   route=g['route'];domain=f"HUNTER_FIXED_GATE_RESEARCH_V1:{route}:{g['epochBits']}:{g['durationHoursBits']}:{g['relativeDepthBits']}";pp=sb(g['periodBits'])
   matches=[(lane,n)for (lane,n),rows in inputs.items()if len(rows)==g['inputRows']for p0 in (1,2)if identity(domain,p0,pp,pp,1,rows)==g['inputSeriesSha256']]
   assert len(matches)==1
   out.append(evaluate(g,inputs[matches[0]],sb(g['relativeDepthBits']),'direct_'+matches[0][0],g.get('gateStatus')))
assert len(out)==103
summary={}
for kind in sorted(set(x['kind']for x in out)):
 xs=[x for x in out if x['kind']==kind];primary=C.Counter();control=C.Counter()
 for x in xs:
  primary.update(x['phases']['0'])
  for n in ('25','50','75'):control.update(x['phases'][n])
 summary[kind]={'routes':len(xs),'primary':dict(primary),'controls':dict(control),'routes_any_supported_control':sum(x['any_control']for x in xs),'routes_exactly_one_supported_control_event':sum(x['single_supported_control']for x in xs),'gate_statuses':dict(C.Counter(x['gate_status']or'not_recorded'for x in xs))}
print(json.dumps({'plan_sha256':H((P/'PLAN.json').read_bytes()),'artifact_sha256':H(archive.read_bytes()),'routes':len(out),'summaries':summary,'calibrationEligible':False,'FAP':None,'FPP':None,'NFPP':None,'protected_access':False},sort_keys=True,indent=2))
