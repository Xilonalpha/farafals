"""Reproduce the exact A input and total inverse variance of two pinned public real worker fixtures."""
import bisect,hashlib,itertools,json,math,pathlib,statistics,struct,zipfile
import numpy as np
P=pathlib.Path(__file__).parent;H=lambda b:hashlib.sha256(b).hexdigest();plan=json.loads((P/'PLAN.json').read_bytes());tp=P.parent/'public-terminal-worker-52810766364.zip';assert H(tp.read_bytes())==plan['terminal_artifact_sha256']
def read_header(b,pos):
 h={};beg=pos
 while True:
  c=b[pos:pos+80].decode('ascii');pos+=80
  k=c[:8].strip()
  if k=='END':break
  if c[8:10]=='= ':
   v=c[10:].strip()
   if v.startswith("'"):
    v=v[1:v.index("'",1)].strip()
   else:v=v.split('/',1)[0].strip()
   assert k not in h or h[k]==v,k;h[k]=v
 pos=beg+((pos-beg+2879)//2880)*2880
 return h,pos
def read_a(b):
 ph,pos=read_header(b,0); assert ph['NAXIS']=='0'
 h,pos=read_header(b,pos);assert h['XTENSION']=='BINTABLE' and h['TIMESYS']=='TDB' and float(h['BJDREFI'])==2457000 and float(h['BJDREFF'])==0 and float(h.get('TIMEZERO',0))==0
 dtype=np.dtype([(h['TTYPE'+str(i)],{'D':'>f8','E':'>f4','J':'>i4'}[h['TFORM'+str(i)]])for i in range(1,int(h['TFIELDS'])+1)]); assert dtype.itemsize==int(h['NAXIS1']);assert all(f'TSCAL{i}' not in h and f'TZERO{i}' not in h for i in range(1,int(h['TFIELDS'])+1))
 a=np.frombuffer(b,dtype=dtype,count=int(h['NAXIS2']),offset=pos); t,f,s=(a[k].astype(float)for k in ('TIME','PDCSAP_FLUX','PDCSAP_FLUX_ERR')); valid=(a['QUALITY']==0)&np.isfinite(t)&np.isfinite(f)&np.isfinite(s)&(s>0)
 pts=list(zip(map(float,t[valid]),map(float,f[valid]),map(float,s[valid])));assert all(x[0]<y[0] and y[0]-x[0]>=1e-9 for x,y in zip(pts,pts[1:]));return ph,h,pts
def med(values):
 s=sorted(values); n=len(s);assert n>0
 return s[n//2] if n%2 else s[n//2-1]/2+s[n//2]/2
def groups(pts,stride,calc_error):
 out=[];i=0
 while i<len(pts):
  t,f,e=pts[i]; var=e*e;j=i+1
  while j<len(pts) and j-i<stride and pts[j][0]-pts[j-1][0]<=.25:
   tj,fj,ej=pts[j];t+=tj;f+=fj;var+=ej*ej;j+=1
  n=j-i;out.append((t/n,f/n,math.sqrt(var)/n if calc_error else None));i=j
 return out
def window_medians(pts,legacy=False):
 ts=[x[0]for x in pts];fs=[x[1]for x in pts];out=[]
 for ti in ts:
  left=bisect.bisect_left(ts,ti-.5);right=bisect.bisect_right(ts,ti+.5);n=max(1,right-left); step=max(1,n//min(len(pts),512)) if legacy else 1
  v=fs[left:right:step][:min(len(pts),512)] if legacy else fs[left:right]
  out.append(med(v))
 return out
def flatten(pts,native):
 stride=max(2,math.ceil(len(pts)/3600.0))
 if native:
  g=groups(pts,stride,False);m=window_medians(g);ts=[x[0]for x in g];out=[];k=0
  for t,f,e in pts:
   while k+1<len(ts) and ts[k+1]<=t:k+=1
   j=k+1
   if j<len(ts) and ts[j]-ts[k]<=.25 and ts[k]<=t<=ts[j]:
    w=(t-ts[k])/(ts[j]-ts[k]);v=m[k]*(1-w)+m[j]*w
   elif j<len(ts) and abs(ts[j]-t)<abs(ts[k]-t):v=m[j]
   else:v=m[k]
   if math.isfinite(v) and v>0:
    y=f/v-1;err=e/v
    if -1<=y<=.25:out.append((t,y,err))
  return out
 g=groups(pts,stride,True); m=window_medians(g,True)
 return [(t,f/v-1,e/v) for (t,f,e),v in zip(g,m) if math.isfinite(v) and v>0 and -1<=f/v-1<=.25]
def fb(x):return struct.unpack('>d',struct.pack('>Q',int(x)))[0]
def input_digest(rows):
 t0=rows[0][0];fs=sorted(y for _,y,_ in rows);n=len(fs);m=fs[n//2] if n%2 else (fs[n//2-1]+fs[n//2])/2
 w=[1/(e*e)for _,_,e in rows]; data=[t-t0 for t,_,_ in rows]+[y-m for _,y,_ in rows]+w
 return H(struct.pack('>dq',t0,len(data))+b''.join(struct.pack('>d',v)for v in data)),w
def mask_rows(rows,masks):
 return [(t,y,e)for t,y,e in rows if not any(abs((t-fb(m['epochBits']))-round((t-fb(m['epochBits']))/fb(m['periodBits']))*fb(m['periodBits']))<=min(fb(m['durationHoursBits'])/24,fb(m['periodBits'])/8)for m in masks)]
out=[]
with zipfile.ZipFile(tp)as terminal:
 for aid,sha in plan['original_public_artifacts'].items():
  ap=P/f'artifact-{aid}.zip';assert H(ap.read_bytes())==sha
  scope='INDEX_ROSTER' if aid=='18071918422' else 'KNOWN_HOST_RESIDUALS'; tic='231717326' if scope=='INDEX_ROSTER'else '259377017';tpre=f'terminal-output/{tic}/custody/'
  tr=json.loads(terminal.read(tpre+'terminal-receipt.json'));assert tr['campaign']==scope
  product=next(r for r in tr['verifiedProducts'] if r['lane']=='FITS_A')
  with zipfile.ZipFile(ap)as z:b=z.read('terminal-output/custody/fits/'+product['sha256']+'.fits')
  assert H(b)==product['sha256'];ph,h,pts=read_a(b); assert ph['TICID']==h['TICID']==tic and int(ph['SECTOR'])==product['sector'] and len(pts)==product['rawCadences']
  native=product['photometricProvenance']['samplingPolicy']=='NATIVE_TIMESTAMPS';rows=flatten(pts,native); assert len(rows)==product['retainedCadences'],(scope,len(rows),product['retainedCadences'])
  passn=2 if scope=='INDEX_ROSTER' else 1
  grid=next(v for v in tr['completedGrids'] if v['pass']==passn and v['band']=='STANDARD');masks=[]
  if passn==2:
   seqs=[x['detail']['maskResearchEvidence']['maskSequence'] for x in tr['analysisLaneTrace']['lanes'] if 'maskResearchEvidence' in x.get('detail',{})]
   assert len(seqs)==1 and len(seqs[0])==1;masks=seqs[0]
  assert len(masks)==grid['gridExecutionScope']['appliedMaskCount'];res=mask_rows(rows,masks);assert len(res)==grid['gridExecutionScope']['residualDiscoveryCadences'],(scope,len(res))
  digest,w=input_digest(res)
  shots=[]
  for n in terminal.namelist():
   if n.startswith(tpre+'reviews/')and n.endswith('.json'):
    bb=terminal.read(n);assert H(bb)==pathlib.Path(n).stem; rv=json.loads(bb)
    if rv.get('searchTermination') and 'astropyBls' in rv['diagnostic']:shots=rv['diagnostic']['astropyBls']['trialOutcomes']
  assert len(shots)==12; j={r['rankJournalIdentitySha256']for r in shots};assert len(j)==1
  statuses=[]
  for n in terminal.namelist():
   if n.startswith(tpre+'native-rank-status-v2/') and n.endswith('.json'):
    bb=terminal.read(n);assert H(bb)==pathlib.Path(n).stem;rv=json.loads(bb)
    if rv['rankJournalIdentitySha256'] in j:statuses.append(rv)
  assert len(statuses)==12 and len({r['preparedInputSha256']for r in statuses})==1
  expected=statuses[0]['preparedInputSha256']; assert digest==expected,(scope,digest,expected)
  W=0.
  for v in w:W+=v
  W2=math.fsum(w); inf=[]
  for r in shots:
   g=r['discoveryScore']['geometry'];d,e,L=(g[k]for k in ('relativeDepth','conditionalDepthError','logLikelihood'));i=2*L/d**2;o=1/(e**2-1/i);inf.append(i+o)
  out.append({'scope':scope,'fits_sha256':product['sha256'],'raw_rows':len(pts),'detrended_rows':len(rows),'residual_rows':len(res),'applied_mask_count':len(masks),'prepared_input_sha256':digest,'prepared_input_SHA_exact':True,'native_rank_count_exact':len(statuses),'direct_ordered_weight_sum':W,'direct_fsum_weight_sum':W2,'ordered_vs_fsum_relative_error':abs(W-W2)/W2,'inferred_vs_direct_weight_max_relative_error':max(abs(v-W)/W for v in inf),'inferred_weight_min':min(inf),'inferred_weight_max':max(inf)})
print(json.dumps({'plan_sha256':H((P/'PLAN.json').read_bytes()),'records':out,'no_protected_access':True,'new_provider_photometry_requests':0,'FAP':None,'FPP':None,'NFPP':None},indent=2,sort_keys=True))
