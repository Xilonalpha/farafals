import ast,collections,hashlib,zipfile,json,pathlib,struct,math
import numpy as np
P=pathlib.Path(__file__).parent;R=P.parent;H=lambda b:hashlib.sha256(b).hexdigest()
m=ast.parse((R/'terminal-history-binding/verify.py').read_text());pins=ast.literal_eval(next(x.value for x in m.body if isinstance(x,ast.Assign)and any(isinstance(t,ast.Name)and t.id=='ARCHIVES'for t in x.targets)))
seen=set();cases={};occ=collections.Counter()
def walk(data,anc=()):
 if isinstance(data,dict):
  for k,v in data.items():
   if k in ('sweetReview','secondaryModelShift') and isinstance(v,dict):
    q=next((x for x in reversed(anc+(data,))if 'dominantTrial'in x),None)
    clock=q['dominantTrial']if q else None
    if isinstance(clock,dict):
     key=json.dumps([clock[k]for k in('trialPeriodDays','epochBtjd','durationHours')],separators=(',',':'))
     item=cases.setdefault(key,{'clock':[clock[k]for k in('trialPeriodDays','epochBtjd','durationHours')],'entries':{},'sources':set()})
     if k in item['entries']:assert item['entries'][k]==v
     else:item['entries'][k]=v
     item['sources'].add(a);occ[k]+=1
   if k=='candidateRawJson' and isinstance(v,str):
    assert H(v.encode())==data['candidateBytesSha256'];walk(json.loads(v),anc+(data,))
   else:walk(v,anc+(data,))
 elif isinstance(data,list):
  for v in data:walk(v,anc)
for a,h in pins.items():
 assert H((R/a).read_bytes())==h
 with zipfile.ZipFile(R/a)as z:
  for f in z.namelist():
   if not f.endswith('.json'):continue
   b=z.read(f);hh=H(b)
   if hh in seen:continue
   seen.add(hh)
   try:walk(json.loads(b))
   except (ValueError,TypeError):pass
assert len(cases)==2 and occ=={'sweetReview':9,'secondaryModelShift':9}
assert all(set(v['entries'])=={'sweetReview','secondaryModelShift'} for v in cases.values())
# Reuse the exact raw series previously recovered from original public FITS, once.
raw=(R/'terminal-harmonic-reconstruction/LOCAL_INPUT.bin').read_bytes();assert H(raw)=='23d35e540191e81db2f1c972f1c88ad16d8561b6ae26a0b6026a0e65e271b2f9'
rec=json.loads((R/'terminal-harmonic-reconstruction/LOCAL_INDEPENDENT.json').read_text());assert struct.unpack_from('>i',raw)[0]==2
f=(R/'upstream_physical.py').read_bytes();assert H(f)=='f32e16d92e6da3e06604fe40088443d97c12f6875a80104f1f50f6b7d484943c';fn=[n for n in ast.parse(f).body if isinstance(n,ast.FunctionDef)and n.name=='flatten'];assert len(fn)==1;exec(compile(ast.Module(body=fn,type_ignores=[]),'exact_pinned_flatten','exec'),globals())
pos=4;data={};payload=bytearray(struct.pack('>i',2));fits={}
for i in range(2):
 side,n,*_=struct.unpack_from('>ci3d',raw,pos);pos+=29;side=side.decode();triples=raw[pos:pos+n*24];pos+=len(triples);assert H(triples)==rec['rows'][i]['series_words_sha256']
 t,f,e=np.frombuffer(triples,dtype='>f8').reshape(n,3).astype(float).T;assert np.all(np.diff(t)>0)
 tt,y,s=flatten((t,f,e),None);assert np.array_equal(tt,t)
 data[side]=(t,f,e,y,s);fits[side]=rec['rows'][i]['fits_sha256'];payload.extend(struct.pack('>ci',side.encode(),n));payload.extend(np.column_stack((t,f,e,y,s)).astype('>f8').tobytes())
assert pos==len(raw)
def folded(side,p,e,h):
 t,f,er,y,dy=data[side];width=h/24/p;ph=(t-e)/p;ph=ph-np.floor(ph);sel=(ph>=width/2)&(ph<1-width/2);idx=np.argsort(ph[sel],kind='stable');ph=ph[sel][idx];y=y[sel][idx];w=(1/(dy[sel]**2))[idx]
 # exact prefix-sum ordering while independently vectorizing all candidate windows.
 W=np.r_[0,np.cumsum(w)];Y=np.r_[0,np.cumsum(w*y)]
 return ph,y,w,W,Y
def measurements(x,centers,width):
 ph,y,w,W,Y=x;lo=np.searchsorted(ph,centers-width/2,side='left');hi=np.searchsorted(ph,centers+width/2,side='left');n=hi-lo;wi=W[hi]-W[lo];wo=W[-1]-wi;fi=Y[hi]-Y[lo];valid=(n>=2)&(len(ph)-n>=2)&(wi>0)&(wo>0)
 with np.errstate(divide='ignore',invalid='ignore'):
  depth=(Y[-1]-fi)/wo-fi/wi;err=np.sqrt(1/wi+1/wo)
 valid&=np.isfinite(depth)&np.isfinite(err)&(err>0);return lo,hi,n,depth,err,valid
def sweet(side,p,e,h):
 t,f,_,_,_=data[side];median=np.median(f);nearest=np.floor((t-e)/p+.5);selected=np.abs(t-(e+nearest*p))>=h/48;y=f[selected]/median-1;y=y-y.mean();out=[]
 for n in(p/2,p,p*2):
  phase=np.fmod(t[selected]-e+n,n);eff=phase.max();ang=2*np.pi*phase/eff;D=np.column_stack((np.sin(ang),np.cos(ang)));coef,_,rank,_=np.linalg.lstsq(D,y,rcond=None);assert rank==2
  res=y-D@coef;amplitude=np.hypot(*coef)*1e6;se=np.sqrt(2*np.dot(res,res)/(len(y)-2)/len(y))*1e6
  out.append({'nominalPeriodDays':n,'effectiveFitPeriodDays':float(eff),'amplitudePpm':float(amplitude),'residualScaleErrorPpm':float(se),'nominalAmplitudeRatioNotCalibrated':float(amplitude/se),'outOfTransitRows':len(y)})
 return out
out=[];payload.extend(struct.pack('>i',len(cases)))
for key,item in sorted(cases.items()):
 p,e,h=item['clock'];payload.extend(struct.pack('>3d',p,e,h));v=item['entries'];width=h/24/p;fa=folded('A',p,e,h);fb=folded('B',p,e,h)
 ph=fa[0];edges=np.sort(np.r_[[width,1-width],(ph-width/2)[(ph-width/2>width)&(ph-width/2<1-width)],(ph+width/2)[(ph+width/2>width)&(ph+width/2<1-width)]])
 left=edges[:-1];right=edges[1:];mid=left[right>left]+(right[right>left]-left[right>left])/2;centers=np.r_[edges[0],mid,edges[-1]]
 lo,hi,n,depth,err,valid=measurements(fa,centers,width);pos=valid&(depth>0);rank=np.where(pos,depth/err,-np.inf);idx=int(np.argmax(rank));assert pos[idx]
 selected=float(centers[idx]);b=measurements(fb,np.array([selected]),width);assert b[-1][0]
 def describe(phase,n,d,err,x):return {'phase':phase,'depthPpm':float(d*1e6),'conditionalWhiteErrorPpm':float(err*1e6),'inside':int(n),'outside':len(x[0])-int(n)}
 independent={'A':describe(selected,n[idx],depth[idx],err[idx],fa),'B_fixedASecondaryPhase':describe(selected,b[2][0],b[3][0],b[4][0],fb)}
 for side in independent:
  ex=v['secondaryModelShift'][side];got=independent[side]
  assert got['phase']==ex['phase'] and got['inside']==ex['inside'] and got['outside']==ex['outside']
  for k in ('depthPpm','conditionalWhiteErrorPpm'):assert abs(got[k]-ex[k])<1e-7*max(1,abs(ex[k]))
 swe={}
 for side in 'AB':
  ex=v['sweetReview'][side];assert len(ex)==1 and ex[0]['fitsSha256']==fits[side] and ex[0]['status']=='EVALUATED'
  got=sweet(side,p,e,h);assert len(ex[0]['fits'])==len(got)==3
  for x,y in zip(got,ex[0]['fits'],strict=True):
   assert x['outOfTransitRows']==y['outOfTransitRows']
   for k in x:
    if k!='outOfTransitRows':assert abs(x[k]-y[k])<1e-7*max(1,abs(y[k]))
  swe[side]=got
 out.append({'clock':item['clock'],'stored':v,'independent_shift':independent,'independent_sweet':swe,'A_evaluated_centers':len(centers),'A_distinct_window_memberships':len(set(zip(lo.tolist(),hi.tolist()))),'A_estimable_centers':int(valid.sum()),'A_positive_centers':int(pos.sum()),'A_max_conditional_ratio':float(rank[idx]),'B_only_fixed_A_selected':True,'source_archives':sorted(item['sources'])})
(P/'LOCAL_INPUT.bin').write_bytes(payload);(P/'LOCAL_INDEPENDENT.json').write_text(json.dumps({'cases':out,'occurrences':dict(occ),'input_sha256':H(payload),'fits_source_sha256':fits,'archive_sha256':pins},sort_keys=True,indent=2)+'\n')
print('INDEPENDENT_PHASE_AND_SWEET_MATCH',len(out),sum(x['A_evaluated_centers']for x in out))
