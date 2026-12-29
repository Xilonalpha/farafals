import ast,collections,hashlib,json,math,sys,zipfile
from pathlib import Path
import numpy as np
p=Path(sys.argv[1]); H=lambda b:hashlib.sha256(b).hexdigest(); d=p/'terminal-control-peer'
def pin(path,sha):
 b=path.read_bytes();assert H(b)==sha,(path,H(b));return b
plan=pin(d/'PLAN.json','65a0184e3dd9e88176586b4aa47dc12637c24a0fafe5e81f9d373331a4476495')
src=pin(p/'audit_sap_depth.py','0dfc03840cc9848a7ad7a39a22b9263382cbe3583ff48532fda9f3940166a505')
exec(compile(ast.Module(body=[x for x in ast.parse(src.decode()).body if isinstance(x,ast.FunctionDef) and x.name=='hdus'],type_ignores=[]),'hdus','exec'))
dv=json.loads(pin(p/'dvr-metadata/SPOC_DVR_RESULT.json','3b378828ab1a34d881fde166b70c8284c942e62f99bcd3badb72854ca74fded3'))['events']
a=json.loads(pin(p/'terminal-control-origin/A_ONLY_RESULT.json','586b831466d00307d9074f77e8c841d8c3a3a3c92849846b9d404770d6e3d8fd'))
b=json.loads(pin(p/'terminal-control-origin/PLAN.json','2b60a318aaf32fab39a276fa5cf76b3d73fbf0b9d879a52ad409e867f85f1f72'))
archives={231717326:('public-terminal-231717326-52347294161.zip','cec3f599f28d527463127e935f89907997e77f823d65b83a046ec22ea2673a32'),259377017:('public-terminal-259377017-52355857752.zip','4bf4a64596436808c388661d3135554506e96690c2e037f8b955f7fdbf933675')}
products={}
for tic,(name,sha) in archives.items():
 with zipfile.ZipFile(p/name) as z:
  assert H((p/name).read_bytes())==sha
  for name in z.namelist():
   if not name.endswith('.fits'):continue
   raw=z.read(name);assert H(raw)==Path(name).stem;h=list(hdus(raw));ph,lc=h[0][0],h[1][0]
   if int(ph['SECTOR'])!=98:continue
   assert int(ph['TICID'])==int(lc['TICID'])==tic and lc['TIMESYS']=='TDB' and lc['BJDREFI']=='2457000' and float(lc['BJDREFF'])==0
   dt=np.dtype([(lc['TTYPE'+str(i)],{'D':'>f8','E':'>f4','J':'>i4'}[lc['TFORM'+str(i)]]) for i in range(1,int(lc['TFIELDS'])+1)]);assert dt.itemsize==int(lc['NAXIS1'])
   x=np.frombuffer(h[1][1],dtype=dt,count=int(lc['NAXIS2']));t=x['TIME'].astype(float);keep=(x['QUALITY']==0)&np.isfinite(t)
   for label in ('SAP_FLUX','PDCSAP_FLUX'):
    for k in (label,label+'_ERR'):keep&=np.isfinite(x[k])&(x[k]>0)
   evs=[e for e in dv if int(e['tic'])==tic and e['sector']==97];assert evs
   for ev in evs:
    f=ev['fit'];per,E,D=(f[k]['value'] for k in ('orbitalPeriodDays','transitEpochBtjd','transitDurationHours'));sp,se,sd=(f[k]['uncertainty'] for k in ('orbitalPeriodDays','transitEpochBtjd','transitDurationHours'));assert min(sp,se,sd)>=0
    with np.errstate(invalid='ignore'):
     cycles=np.rint((t-E)/per);dist=abs(t-E-cycles*per);keep&=~(dist<=D/48+sd/48+se+abs(cycles)*sp)
   assert np.all(np.diff(x['CADENCENO'])>0)
   products[tic]=(x,keep,(ph['CAMERA'],ph['CCD']),H(raw))
assert len(products)==2 and len(set(v[2] for v in products.values()))==1
def fit(x,idx,inside):
 out={}
 for label in ('SAP_FLUX','PDCSAP_FLUX'):
  f=x[label][idx].astype(float);s=x[label+'_ERR'][idx].astype(float);w=1/s**2
  wi=w[inside].sum();wo=w[~inside].sum();mi=np.dot(w[inside],f[inside])/wi;mo=np.dot(w[~inside],f[~inside])/wo
  # conditional photon-error scale only; correlation and baseline uncertainty unknown.
  depth=(mo-mi)/mo;err=math.sqrt(1/wi+1/wo)/mo
  out[label]={'depth_ppm':float(depth*1e6),'formal_error_ppm':float(err*1e6),'conditional_white_z':float(depth/err)}
 return out
rows={};total=collections.Counter()
for r,q in zip(a['rows'],b['rows'],strict=True):
 for k in ('tic','pass','lane','rank','seal_sha256'):assert r[k]==q[k]
 tic=r['tic'];peer=next(k for k in products if k!=tic);x,kx,_,sha=products[tic];y,ky,_,_=products[peer];assert sha==q['B_fits_sha256']
 c,i,j=np.intersect1d(x['CADENCENO'],y['CADENCENO'],assume_unique=True,return_indices=True);t=x['TIME'][i].astype(float);good=kx[i]&ky[j];width=q['clock_P_E_H_depthPpm'][2]/24
 for ph in r['phases']:
  if not ph['phase']:continue
  for event in ph['events']:
   if event['A_catalog_nominal_union']!=0:continue
   key0=str(bool(event['hit']));total['instances_'+key0]+=1
   u=t-event['center_btjd'];mask=good&(abs(u)<=1.5*width);inside=abs(u[mask])<=width/2;left=u[mask]<-width/2;right=u[mask]>width/2
   if not (inside.any() and left.any() and right.any()):total['unavailable_'+key0]+=1;continue
   cc=c[mask];key=(tic,tuple(cc[inside].tolist()),tuple(cc[left].tolist()),tuple(cc[right].tolist()))
   if key not in rows:
    rows[key]={'tic':tic,'peer':peer,'raw_cadence_window_sha256':H(np.asarray(key[1]+(-1,)+key[2]+(-1,)+key[3],dtype='<i8').tobytes()),'counts':[int(inside.sum()),int(left.sum()),int(right.sum())],'gate_instances':[],'target':fit(x,i[mask],inside),'peer_flux':fit(y,j[mask],inside)}
   rows[key]['gate_instances'].append(bool(event['hit']))
ll=list(rows.values()); summary=[]
for role in ('ALL_HITS','ALL_NONHITS','MIXED'):
 rr=[x for x in ll if ('ALL_HITS' if all(x['gate_instances']) else 'ALL_NONHITS' if not any(x['gate_instances']) else 'MIXED')==role]
 s={'gate_class':role,'unique_window_masks':len(rr),'by_flux':{}}
 for col in ('SAP_FLUX','PDCSAP_FLUX'):
  if not rr:continue
  v=np.asarray([x['target'][col]['conditional_white_z'] for x in rr]);w=np.asarray([x['peer_flux'][col]['conditional_white_z'] for x in rr])
  s['by_flux'][col]={'median_target_conditional_white_z':float(np.median(v)),'median_peer_conditional_white_z':float(np.median(w)),'both_positive':int(((v>0)&(w>0)).sum()),'peer_positive':int((w>0).sum()),'descriptive_pearson':float(np.corrcoef(v,w)[0,1]) if len(v)>1 and v.std()>0 and w.std()>0 else None}
 summary.append(s)
print(json.dumps({'scope':'CONTROL_WINDOW_SAME_DETECTOR_PEER_DESCRIPTIVE_NO_FAP','plan_sha256':H(plan),'input_fits_sha256':{str(k):v[3] for k,v in products.items()},'input_instances':dict(total),'summary':summary,'rows':ll,'FAP':None,'FPP':None,'NFPP':None,'protected_access':False,'new_photometry':0},sort_keys=True,separators=(',',':'),allow_nan=False))
