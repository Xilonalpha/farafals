"""Fixed A ephemeris, original SAP/PDCSAP paired-cadence depth diagnostic; not a new detection or source localization."""
import hashlib,json,math,zipfile,sys,re
from pathlib import Path
import numpy as np
p=Path(sys.argv[1]); H=lambda b:hashlib.sha256(b).hexdigest()
def hdus(b):
 pos=0
 while pos<len(b):
  hdr={};start=pos
  for i in range(start,len(b),80):
   card=b[i:i+80].decode('ascii');k=card[:8].strip()
   if k=='END':pos=start+((i-start+80+2879)//2880)*2880;break
   if card[8:10]=='= ':
    q=card[10:].lstrip();v=q.split("'",2)[1].strip() if q.startswith("'") else q.split('/',1)[0].strip();assert k not in hdr;hdr[k]=v
  else:raise ValueError('missing FITS END')
  n=int(hdr['NAXIS']);bp=abs(int(hdr['BITPIX']));nn=0 if n==0 else math.prod(int(hdr[f'NAXIS{i}']) for i in range(1,n+1));nb=(nn+int(hdr.get('PCOUNT',0)))*int(hdr.get('GCOUNT',1))*bp//8;end=pos+((nb+2879)//2880)*2880;assert end<=len(b) and end>start and 'CHECKSUM' in hdr
  checksum=int(np.frombuffer(b[start:end],dtype='>u4').astype(np.uint64).sum());
  while checksum>>32:checksum=(checksum&0xffffffff)+(checksum>>32)
  assert checksum==0xffffffff
  yield hdr,b[pos:pos+nb];pos=end
 assert pos==len(b)
fn=p/'exact-app-residual-success.zip'; assert H(fn.read_bytes())=='44c80870a5fd78a5dc51c625227742ae1be07ba5868339d0a071fa4f8ff882e0'
with zipfile.ZipFile(fn) as z:
 n='terminal-output/231717326/custody/reviews/90/900f798c386c3b46fdfd93d6ffcbab72f1824721f22733c6d430292cb1ddbeb1.json';raw=z.read(n);assert H(raw)==Path(n).stem;diag=json.loads(raw)['diagnostic'];assert H(diag['candidateRawJson'].encode())==diag['candidateBytesSha256'];c=json.loads(diag['candidateRawJson']);assert c['tic']==231717326 and c['sectorA']==97 and c['sectorB']==98
P,E,D=c['period'],c['epoch'],c['duration']/24; depth=c['depth']/1e6;result={'scope':'PAIRED_RAW_SAP_PDCSAP_FIXED_A_DESCRIPTIVE_NO_NEW_FIT_NO_FAP','source_candidate_sha256':diag['candidateBytesSha256'],'A_ephemeris':{'period_days':P,'epoch_btjd':E,'duration_days':D,'PDCSAP_local_depth_ppm':c['depth']},'protected_access':False,'new_photometry_downloads':0,'sectors':[]}
f=p/'public-terminal-231717326-52347294161.zip';assert H(f.read_bytes())=='cec3f599f28d527463127e935f89907997e77f823d65b83a046ec22ea2673a32'
with zipfile.ZipFile(f) as z:
 for n in z.namelist():
  if not n.endswith('.fits'):continue
  b=z.read(n);assert H(b)==Path(n).stem;hh=list(hdus(b));ph,h=hh[0][0],hh[1][0];assert ph['TICID']==h['TICID']=='231717326' and h['TIMESYS']=='TDB' and int(h['BJDREFI'])==2457000 and float(h['BJDREFF'])==0;sector=int(ph['SECTOR']);assert H(b)==c['shaA' if sector==97 else 'shaB'];cols={};offset=0
  for i in range(1,int(h['TFIELDS'])+1):
   fmt=h[f'TFORM{i}'];assert fmt in ('D','E','J') and f'TSCAL{i}' not in h and f'TZERO{i}' not in h;dt={'D':'>f8','E':'>f4','J':'>i4'}[fmt];cols[h[f'TTYPE{i}']]=(offset,dt);offset+=np.dtype(dt).itemsize
  assert offset==int(h['NAXIS1']);data=hh[1][1];a={k:np.ndarray((int(h['NAXIS2']),),dtype=dt,buffer=data,offset=off,strides=(offset,)).astype('float64') for k,(off,dt) in cols.items() if k in ('TIME','QUALITY','SAP_FLUX','PDCSAP_FLUX','SAP_FLUX_ERR','PDCSAP_FLUX_ERR')};t=a['TIME'];ok=(a['QUALITY']==0)&np.isfinite(t)
  for k in ('SAP_FLUX','PDCSAP_FLUX','SAP_FLUX_ERR','PDCSAP_FLUX_ERR'):ok&=np.isfinite(a[k]);ok&=a[k]>0
  lo,hi=float(t[np.isfinite(t)].min()),float(t[np.isfinite(t)].max());crows=float(h['CROWDSAP']);assert 0<crows<1;events=[]
  for k in range(math.ceil((lo-E-2.5*D)/P),math.floor((hi-E+2.5*D)/P)+1):
   center=E+k*P;dt=t-center;inside=ok&(abs(dt)<=D/2);left=ok&(dt>=-2.5*D)&(dt<=-1.5*D);right=ok&(dt>=1.5*D)&(dt<=2.5*D);row={'ordinal':k,'center_btjd':center,'in_count':int(inside.sum()),'left_count':int(left.sum()),'right_count':int(right.sum())}
   # Every event retained; compute only if both flanks and in-window measured. Not a complete-transit or significance criterion.
   if inside.any() and left.any() and right.any():
    depths={}
    for key in ('SAP_FLUX','PDCSAP_FLUX'):
     base=(np.median(a[key][left])+np.median(a[key][right]))/2;d=1-np.median(a[key][inside])/base;depths[key]=float(d)*1e6
    row.update({'status':'ESTIMABLE_LOCAL_MEDIANS_NOT_FULL_TRANSIT','depth_ppm':depths,'SAP_over_PDCSAP_if_nonzero':depths['SAP_FLUX']/depths['PDCSAP_FLUX'] if depths['PDCSAP_FLUX']!=0 else None})
   else:row['status']='MISSING_IN_OR_FLANK'
   events.append(row)
  est=[r for r in events if 'depth_ppm'in r];result['sectors'].append({'sector':sector,'fits_sha256':H(b),'all_HDU_checksums_valid':len(hh),'common_valid_cadences':int(ok.sum()),'CROWDSAP':crows,'FLFRCSAP':float(h['FLFRCSAP']),'conditional_ideal_SAP_depth_ppm_from_A_PDCSAP':crows*depth*1e6,'conditional_ideal_minimum_contaminant_relative_other':(crows*depth)/(1-crows*depth),'events':events,'estimable_events':len(est),'median_depth_ppm':{k:float(np.median([r['depth_ppm'][k] for r in est])) if est else None for k in ('SAP_FLUX','PDCSAP_FLUX')},'median_event_SAP_PDCSAP_ratio':float(np.median([r['SAP_over_PDCSAP_if_nonzero'] for r in est if r['SAP_over_PDCSAP_if_nonzero'] is not None])) if est else None})
result['sectors'].sort(key=lambda s:s['sector']);assert [s['sector'] for s in result['sectors']]==[97,98];print(json.dumps(result,sort_keys=True,indent=2,allow_nan=False))
