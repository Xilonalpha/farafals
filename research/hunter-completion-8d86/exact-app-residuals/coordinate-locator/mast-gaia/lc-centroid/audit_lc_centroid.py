"""Descriptive fixed-A LC moment/position-correction diagnostic; not TPF difference imaging or source identification."""
import hashlib,json,math,zipfile,sys,ast
from pathlib import Path
import numpy as np
p=Path(sys.argv[1]); H=lambda b:hashlib.sha256(b).hexdigest()
# Reuse the exact already verified FITS checksum reader without triggering its CLI.
source=p/'audit_sap_depth.py';assert H(source.read_bytes())=='0dfc03840cc9848a7ad7a39a22b9263382cbe3583ff48532fda9f3940166a505';mod=ast.parse(source.read_text());exec(compile(ast.Module(body=[x for x in mod.body if isinstance(x,ast.FunctionDef) and x.name=='hdus'],type_ignores=[]),'hdus','exec'))
prior=p/'SAP_DEPTH_RESULT.json';assert H(prior.read_bytes())=='d67e7b3984aae8da10fc0865eadafd82b0d3a008d3fcd614ebd4ec439b397e5b';prev=json.loads(prior.read_text());P,E,D=(prev['A_ephemeris'][k] for k in ('period_days','epoch_btjd','duration_days'))
gpath=p/'FIELD_RESULT.json';assert H(gpath.read_bytes())=='a32584da4f89110448b397367821040ec20382b3e13a4b193553cfd09e3d8653';geo=json.loads(gpath.read_text())['cases']['231717326'];target=next(r for r in geo['rows'] if r['is_target']);neighbor=next(r for r in geo['rows'] if r['source_id']=='4771907132001529216')
result={'scope':'LC_MOMENT_CENTROID_FIXED_A_GEOMETRY_DESCRIPTIVE_NO_PRF_NO_DIFFERENCE_IMAGE_NO_FAP','prior_sap_depth_sha256':H(prior.read_bytes()),'field_geometry_sha256':H(gpath.read_bytes()),'A_ephemeris':prev['A_ephemeris'],'phases':[0,.25,.5,.75],'no_protected_access':True,'new_photometry_downloads':0,'explicit_limitations':['PSF_COLUMNS_MAY_BE_UNAVAILABLE','MOMENT_AND_POS_CORR_ERRORS_NOT_FULL_TEMPORAL_COVARIANCE','PHASE_CONTROLS_NOT_CERTIFIED_NULL','INVERTED_LOST_MOMENT_NOT_SKY_SOURCE_OR_PRF','NO_INDEPENDENCE_BETWEEN_EVENTS_OR_SECTORS_ASSUMED'],'sectors':[]}
f=p/'public-terminal-231717326-52347294161.zip';assert H(f.read_bytes())=='cec3f599f28d527463127e935f89907997e77f823d65b83a046ec22ea2673a32'
def stats(ar):
 return {'median':np.median(ar,axis=0).tolist(),'mean':np.mean(ar,axis=0).tolist(),'sample_covariance_not_error_of_mean':np.cov(ar,rowvar=False,ddof=1).tolist() if len(ar)>1 else None}
with zipfile.ZipFile(f) as z:
 for n in z.namelist():
  if not n.endswith('.fits'):continue
  b=z.read(n);assert H(b)==Path(n).stem;hh=list(hdus(b));ph,h,ap=hh[0][0],hh[1][0],hh[2][0];assert ph['TICID']==h['TICID']=='231717326' and h['TIMESYS']=='TDB' and int(h['BJDREFI'])==2457000 and float(h['BJDREFF'])==0;sector=int(ph['SECTOR']);assert H(b)==next(s['fits_sha256'] for s in prev['sectors'] if s['sector']==sector)
  cols={};offset=0
  for i in range(1,int(h['TFIELDS'])+1):
   fmt=h[f'TFORM{i}'];assert fmt in ('D','E','J') and f'TSCAL{i}' not in h and f'TZERO{i}' not in h;dt={'D':'>f8','E':'>f4','J':'>i4'}[fmt];cols[h[f'TTYPE{i}']]=(offset,dt);offset+=np.dtype(dt).itemsize
  assert offset==int(h['NAXIS1']);data=hh[1][1];a={k:np.ndarray((int(h['NAXIS2']),),dtype=dt,buffer=data,offset=off,strides=(offset,)).astype('float64') for k,(off,dt) in cols.items()};t=a['TIME'];ok=(a['QUALITY']==0)&np.isfinite(t)
  for k in ('SAP_FLUX','PDCSAP_FLUX','SAP_FLUX_ERR','PDCSAP_FLUX_ERR'):ok&=np.isfinite(a[k]);ok&=a[k]>0
  common_photometric=int(ok.sum());psf=ok.copy()
  for k in ('PSF_CENTR1','PSF_CENTR2','PSF_CENTR1_ERR','PSF_CENTR2_ERR'):psf&=np.isfinite(a[k])
  for k in ('MOM_CENTR1','MOM_CENTR2','MOM_CENTR1_ERR','MOM_CENTR2_ERR','POS_CORR1','POS_CORR2'):ok&=np.isfinite(a[k])
  for k in ('MOM_CENTR1_ERR','MOM_CENTR2_ERR'):ok&=a[k]>0
  mom=np.stack((a['MOM_CENTR1'],a['MOM_CENTR2']),axis=1);pos=np.stack((a['POS_CORR1'],a['POS_CORR2']),axis=1);err=np.stack((a['MOM_CENTR1_ERR'],a['MOM_CENTR2_ERR']),axis=1);F=a['SAP_FLUX'];raworigin=np.array([float(ap['CRVAL1P']),float(ap['CRVAL2P'])]);assert ap['CRPIX1P']==ap['CRPIX2P']=='1';tar=raworigin+np.array(next(x['nominal_pixel_1based'] for x in target['memberships'] if x['sector']==sector))-1;nei=raworigin+np.array(next(x['nominal_pixel_1based'] for x in neighbor['memberships'] if x['sector']==sector))-1;vec=nei-tar;unit=vec/np.linalg.norm(vec)
  lo,hi=float(t[np.isfinite(t)].min()),float(t[np.isfinite(t)].max());out={'sector':sector,'fits_sha256':H(b),'all_HDU_checksums_valid':len(hh),'common_photometric_cadences':common_photometric,'common_moment_and_motion_cadences':int(ok.sum()),'PSF_valid_cadences':int(psf.sum()),'conditional_target_raw_pixel':tar.tolist(),'conditional_neighbor_raw_pixel':nei.tolist(),'conditional_target_to_neighbor_vector_pixels':vec.tolist(),'phases':[]}
  for phase in result['phases']:
   events=[]
   for k in range(math.ceil((lo-E-2.5*D)/P-phase),math.floor((hi-E+2.5*D)/P-phase)+1):
    center=E+(k+phase)*P;delta=t-center;inside=ok&(abs(delta)<=D/2);left=ok&(delta>=-2.5*D)&(delta<=-1.5*D);right=ok&(delta>=1.5*D)&(delta<=2.5*D);row={'ordinal':k,'center_btjd':center,'in_count':int(inside.sum()),'left_count':int(left.sum()),'right_count':int(right.sum())}
    if not (inside.any() and left.any() and right.any()):row['status']='MISSING_IN_OR_FLANK';events.append(row);continue
    at=[float(t[x].mean()) for x in (inside,left,right)];w=(at[0]-at[1])/(at[2]-at[1]);assert 0<w<1
    def means(v):return [v[x].mean(axis=0) for x in (inside,left,right)]
    def contrast(v):i,l,r=means(v);return i-((1-w)*l+w*r)
    fi,fl,fr=means(F);fo=(1-w)*fl+w*fr;loss=fo-fi;df=loss/fo
    raw=contrast(mom);motion=contrast(pos);adjusted=contrast(mom-pos);assert np.max(abs(raw-motion-adjusted))<1e-10
    # Formal within-cadence diagonal measurement noise only, not a significance or confidence interval.
    diagv=sum((coef**2)*np.sum(err[x]**2,axis=0)/(int(x.sum())**2) for coef,x in ((1,inside),(1-w,left),(w,right)))
    # Conditional algebra: if SAP and moment are computed from the same invariant aperture,
    # equivalent missing-flux first moment = interpolated off minus in. Remove local motion as a separate variant.
    lost={}
    for key,cent in [('raw',mom),('minus_position_correction',mom-pos)]:
     m_i,m_l,m_r=means(F[:,None]*(cent-raworigin));m_o=(1-w)*m_l+w*m_r
     lost[key]=(raworigin+(m_o-m_i)/loss).tolist() if loss>0 else None
    row.update({'status':'ESTIMABLE_DESCRIPTIVE','flank_interpolation_weight':w,'SAP_relative_mean_loss':float(df),'raw_moment_shift_pixels':raw.tolist(),'position_correction_shift_pixels':motion.tolist(),'moment_minus_position_correction_shift_pixels':adjusted.tolist(),'raw_projection_toward_neighbor_pixels':float(raw@unit),'adjusted_projection_toward_neighbor_pixels':float(adjusted@unit),'formal_diagonal_noise_sigma_pixels_not_calibrated':np.sqrt(diagv).tolist(),'conditional_missing_flux_moment_raw_pixel_not_PRF':lost});events.append(row)
   est=[e for e in events if e['status']=='ESTIMABLE_DESCRIPTIVE'];projs=[e['adjusted_projection_toward_neighbor_pixels'] for e in est];out['phases'].append({'phase':phase,'events':events,'estimable_events':len(est),'median_SAP_relative_mean_loss':float(np.median([e['SAP_relative_mean_loss'] for e in est])) if est else None,'raw_moment_shift':stats(np.array([e['raw_moment_shift_pixels'] for e in est])) if est else None,'position_correction_shift':stats(np.array([e['position_correction_shift_pixels'] for e in est])) if est else None,'adjusted_moment_shift':stats(np.array([e['moment_minus_position_correction_shift_pixels'] for e in est])) if est else None,'adjusted_projection_toward_neighbor_median_pixels':float(np.median(projs)) if est else None,'adjusted_projection_signs':{'negative':sum(v<0 for v in projs),'zero':sum(v==0 for v in projs),'positive':sum(v>0 for v in projs)}})
  result['sectors'].append(out)
result['sectors'].sort(key=lambda s:s['sector']);assert [s['sector'] for s in result['sectors']]==[97,98];print(json.dumps(result,sort_keys=True,indent=2,allow_nan=False))
