"""Public regression pair, exact cadence/quality and descriptive dependence.
No independent null claims, no calibrated statistics, no new photometry."""
import ast,hashlib,json,math,sys,zipfile
from pathlib import Path
import numpy as np
p=Path(sys.argv[1]); H=lambda b:hashlib.sha256(b).hexdigest(); d=p/'instrument-mask-dependence'
assert H((d/'PLAN.json').read_bytes())=='365f015021caadeceefd8fcf909c45e992faf0d4c8f063eec2b59031d6f79b0c'
src=p/'audit_sap_depth.py';assert H(src.read_bytes())=='0dfc03840cc9848a7ad7a39a22b9263382cbe3583ff48532fda9f3940166a505'
mod=ast.parse(src.read_text());exec(compile(ast.Module(body=[x for x in mod.body if isinstance(x,ast.FunctionDef) and x.name=='hdus'],type_ignores=[]),'hdus','exec'))
dv=p/'dvr-metadata/SPOC_DVR_RESULT.json';assert H(dv.read_bytes())=='3b378828ab1a34d881fde166b70c8284c942e62f99bcd3badb72854ca74fded3'; events=json.loads(dv.read_text())['events']
ranges={97:[(1948463,1957974),(1958126,1967822),(1967973,1978054),(1978206,1987797)],98:[(1987948,1998244),(1998396,2008387),(2008538,2018974),(2019126,2029279)]}
archives={'231717326':('public-terminal-231717326-52347294161.zip','cec3f599f28d527463127e935f89907997e77f823d65b83a046ec22ea2673a32'),'259377017':('public-terminal-259377017-52355857752.zip','4bf4a64596436808c388661d3135554506e96690c2e037f8b955f7fdbf933675')}
wanted=['TIME','TIMECORR','CADENCENO','QUALITY','SAP_FLUX','PDCSAP_FLUX','SAP_FLUX_ERR','PDCSAP_FLUX_ERR']
products={}
for tic,(name,sha) in archives.items():
 assert H((p/name).read_bytes())==sha
 with zipfile.ZipFile(p/name) as z:
  for name in z.namelist():
   if not name.endswith('.fits'):continue
   b=z.read(name);assert H(b)==Path(name).stem;h=list(hdus(b));ph,lc=h[0][0],h[1][0];sec=int(ph['SECTOR']);assert ph['TICID']==lc['TICID']==tic and lc['TIMESYS']=='TDB' and lc['BJDREFI']=='2457000' and float(lc['BJDREFF'])==0
   data=h[1][1];cols={};offset=0
   for i in range(1,int(lc['TFIELDS'])+1):
    dt={'D':'>f8','E':'>f4','J':'>i4'}[lc[f'TFORM{i}']];assert f'TSCAL{i}' not in lc and f'TZERO{i}' not in lc
    cols[lc[f'TTYPE{i}']]=(offset,dt);offset+=np.dtype(dt).itemsize
   assert offset==int(lc['NAXIS1']);x={k:np.ndarray((int(lc['NAXIS2']),),dtype=dt,buffer=data,offset=off,strides=(offset,)).astype('float64') for k,(off,dt) in cols.items() if k in wanted}
   assert set(x)==set(wanted); assert np.all(np.diff(x['CADENCENO'])>0)
   q=x['QUALITY'].astype('int64');assert np.all(q==x['QUALITY']) and np.all(q>=0)
   x['QUALITY']=q;x['CADENCENO']=x['CADENCENO'].astype('int64')
   good=(q==0)&np.isfinite(x['TIME'])&np.isfinite(x['TIMECORR'])
   for k in ('SAP_FLUX','PDCSAP_FLUX','SAP_FLUX_ERR','PDCSAP_FLUX_ERR'): good&=(x[k]>0)&np.isfinite(x[k])
   keep=np.ones(len(q),dtype=bool)
   for e in events:
    if e['tic']!=tic or e['sector']!=sec:continue
    P=e['fit']['orbitalPeriodDays']['value'];E=e['fit']['transitEpochBtjd']['value'];D=e['fit']['transitDurationHours']['value']/24
    with np.errstate(invalid='ignore'): on=(abs((x['TIME']-E+P/2)%P-P/2)<=D)&np.isfinite(x['TIME'])
    keep &= ~on
   products[(tic,sec)]={'meta':{'tic':tic,'sector':sec,'camera':int(ph['CAMERA']),'ccd':int(ph['CCD']),'original_fits_sha256':H(b),'all_HDU_checksums_valid':len(h),'native_rows':len(q),'valid_flux_quality_rows':int(good.sum()),'out_of_known_clock_windows_valid':int((good&keep).sum())},'data':x,'good':good,'keep':keep}
assert len(products)==4
def corr(a,b):
 if len(a)<2 or np.std(a)==0 or np.std(b)==0:return None
 return float(np.corrcoef(a,b)[0,1])
def contingency(a,b):
 z=[int((~a&~b).sum()),int((a&~b).sum()),int((~a&b).sum()),int((a&b).sum())]
 return {'neither':z[0],'first_only':z[1],'second_only':z[2],'both':z[3],'phi_descriptive':corr(a.astype(float),b.astype(float))}
def increments(c,a,b,lo,hi,scale):
 # Strict complete common-support bins; anchor to official orbit start, no threshold fitting.
 # An increment requires adjacent complete bins (or paired adjacent rows at scale 1).
 use=(c>=lo)&(c<=hi);c=c[use];a=a[use];b=b[use]
 if len(c)==0:return [],[],0
 idx=(c-lo)//scale
 vals=[]
 for k in np.unique(idx):
  m=idx==k;cs=c[m];start=lo+int(k)*scale
  if len(cs)==scale and np.array_equal(cs,np.arange(start,start+scale)):
   vals.append((int(k),float(a[m].mean()),float(b[m].mean())))
 aa=[];bb=[]
 for x,y in zip(vals,vals[1:]):
  if y[0]!=x[0]+1:continue
  aa.append(y[1]-x[1]);bb.append(y[2]-x[2])
 return aa,bb,len(vals)
rows=[]
for sec in (97,98):
 a=products[('231717326',sec)];b=products[('259377017',sec)];x=a['data'];y=b['data']
 c,i,j=np.intersect1d(x['CADENCENO'],y['CADENCENO'],assume_unique=True,return_indices=True)
 qa=x['QUALITY'][i];qb=y['QUALITY'][j];bits=[k for k in range(1,33) if np.any((qa|qb)&(1<<(k-1)))]
 both_time=np.isfinite(x['TIME'][i])&np.isfinite(y['TIME'][j])&np.isfinite(x['TIMECORR'][i])&np.isfinite(y['TIMECORR'][j])
 td=(x['TIME'][i]-y['TIME'][j])[both_time]*86400; tc=((x['TIME'][i]-x['TIMECORR'][i])-(y['TIME'][j]-y['TIMECORR'][j]))[both_time]*86400
 valid=a['good'][i]&b['good'][j];remain=valid&a['keep'][i]&b['keep'][j]
 rec={'sector':sec,'first':a['meta'],'second':b['meta'],'same_camera_ccd':(a['meta']['camera'],a['meta']['ccd'])==(b['meta']['camera'],b['meta']['ccd']),
      'common_native_cadence_count':len(c),'exact_quality_integer_equal':int((qa==qb).sum()),'quality_nonzero':contingency(qa!=0,qb!=0),
      'quality_bits':{str(k):contingency((qa&(1<<(k-1)))!=0,(qb&(1<<(k-1)))!=0) for k in bits},
      'common_finite_time_and_correction':int(both_time.sum()),'time_difference_s_range':[float(td.min()),float(td.max())],'corrected_spacecraft_time_difference_s_max_abs':float(np.max(np.abs(tc))),
      'common_valid_flux_quality_rows':int(valid.sum()),'common_after_known_clock_masks':int(remain.sum()),'orbits':[]}
 C=c[remain]
 for k,(lo,hi) in enumerate(ranges[sec]):
  rr={'orbit_index':k+1,'cadence_range':[lo,hi],'common_masked_rows':int(((C>=lo)&(C<=hi)).sum()),'flux':{}}
  for label in ('SAP_FLUX','PDCSAP_FLUX'):
   # fixed full-sector descriptive normalizer on common masked points; not a detection fit.
   xa=x[label][i][remain];yb=y[label][j][remain];xa=xa/np.median(xa);yb=yb/np.median(yb)
   rr['flux'][label]={}
   for scale in (1,30,90):
    aa,bb,nb=increments(C,xa,yb,lo,hi,scale)
    rr['flux'][label][str(scale)]={'complete_common_bins':nb,'adjacent_bin_increments':len(aa),'pearson_descriptive':corr(np.asarray(aa),np.asarray(bb))}
  rec['orbits'].append(rr)
 rows.append(rec)
print(json.dumps({'scope':'OBSERVED_PAIR_DESCRIPTIVE_DEPENDENCE_NOT_INDEPENDENT_NULLS_NOT_FAP','plan_sha256':H((d/'PLAN.json').read_bytes()),'source_event_sha256':H(dv.read_bytes()),'sectors':rows,'no_new_photometry':True,'protected_access':False,'FAP':None,'FPP':None,'NFPP':None},sort_keys=True,allow_nan=False,indent=2))
