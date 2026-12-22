import sys,csv,pathlib,os,hashlib,time,inspect,json,math
import numpy as np
import pandas as pd
from scipy.special import logsumexp
from astropy.table import Table
from astropy.io import fits
from astropy.wcs import WCS
from astropy.coordinates import SkyCoord
from astropy import units as u
from astroquery.gaia import Gaia
from astroquery.mast import Catalogs
from triceratops.funcs import query_gaia_background
from triceratops.triceratops import target
import triceratops.marginal_likelihoods as ml
root=pathlib.Path(__file__).parent
r=next(x for x in csv.DictReader(open(root/'frozen.tsv'),delimiter='\t') if x['tic']==sys.argv[1]);tic=int(r['tic']);sec=int(r['sectorA']); N=int(sys.argv[2]); assert N in (10000,100000)
D=root/str(tic);D.mkdir(exist_ok=True); os.chdir(D)
# No live B or catalogue orbital data.
rec={x['filename']:x for x in csv.DictReader(open(root/'receipts.tsv'),delimiter='\t')}
for name in [r['fileA'],r['fileTPF']]:
 assert rec.get(name,{}).get('status')=='DOWNLOADED',f'product unavailable: {name}'
 h=hashlib.file_digest((root/'fits'/name).open('rb'),'sha256').hexdigest(); assert h==rec[name]['sha_or_error']
 if name==r['fileA']:assert h==r['shaA']
period,epoch,dur=[float(r[x]) for x in ['period','epoch','duration_days']]
with fits.open(root/'fits'/r['fileA'],checksum=True) as hd:
 assert int(hd[0].header['TICID'])==tic and int(hd[0].header['SECTOR'])==sec and hd[1].header.get('TIMESYS')=='TDB' and hd[1].header.get('BJDREFI')==2457000
 a=hd[1].data;t,y,e,q=[np.asarray(a[k]) for k in ['TIME','PDCSAP_FLUX','PDCSAP_FLUX_ERR','QUALITY']]
 ra,dec=hd[0].header['RA_OBJ'],hd[0].header['DEC_OBJ']
m=np.isfinite(t)&np.isfinite(y)&np.isfinite(e)&(y>0)&(e>0)&(q==0);t,y,e=t[m],y[m],e[m]; x=(t-epoch+period/2)%period-period/2;cyc=np.rint((t-epoch)/period).astype('int64'); coords=[];flux=[];err=[]
for j in np.unique(cyc):
 mask=(cyc==j)&(np.abs(x)<=2*dur);oot=mask&(np.abs(x)>=dur);tr=mask&(np.abs(x)<dur/2)
 if np.sum(oot)<4 or np.sum(tr)<2 or not (np.any(x[oot]<0) and np.any(x[oot]>0)):continue
 fit=np.polyfit(x[oot],y[oot],1,w=1/e[oot]);pred=np.polyval(fit,x[mask]);assert np.all(pred>0)
 coords.extend(x[mask]);flux.extend(y[mask]/pred);err.extend(e[mask]/pred)
coords,flux,err=map(np.asarray,(coords,flux,err)); assert len(coords)>20; k=np.argsort(coords);coords,flux,err=coords[k],flux[k],err[k];np.savetxt('frozen-fold.tsv',np.c_[coords,flux,err],header='time_days\tflux\tflux_err',delimiter='\t')
# Reference tutorial-style deterministic 100 bins (measured averages only).
idx=np.minimum(np.floor((coords+2*dur)/(4*dur)*100).astype(int),99);assert np.all(idx>=0); rows=[]
for b in range(100):
 mask=idx==b
 if not np.any(mask):continue
 w=err[mask]**-2; rows.append((np.average(coords[mask],weights=w),np.average(flux[mask],weights=w),1/np.sqrt(w.sum()),int(mask.sum())))
a=np.array(rows); assert np.isfinite(a).all() and len(a)>=20; np.savetxt('bins.tsv',a,header='time_days\tflux\tflux_err\tn_native',delimiter='\t'); bx,by,be,native=a.T
with fits.open(root/'fits'/r['fileTPF'],checksum=True) as hd:
 assert int(hd[0].header['TICID'])==tic and int(hd[0].header['SECTOR'])==sec and hd[0].header['RA_OBJ']==ra and hd[0].header['DEC_OBJ']==dec
 a=hd['APERTURE'];rows,cols=np.nonzero(np.bitwise_and(a.data.astype(int),2));assert len(rows)>0; ap=np.column_stack([cols+a.header['CRVAL1P'],rows+a.header['CRVAL2P']]); wcs=WCS(a.header); refcol,refrow=a.header['CRVAL1P'],a.header['CRVAL2P'];np.savetxt('aperture.tsv',ap,fmt='%d',delimiter='\t')
# Exact observed TIC and Gaia data. Use actual coordinate cone rather than stalled name resolver.
catfile=root/f'tic-{tic}.ecsv'
if not catfile.exists():
 Catalogs.TIMEOUT=30; tbl=Catalogs.query_region(SkyCoord(ra,dec,unit='deg'),radius=202.5*u.arcsec,catalog='TIC'); tbl.write(catfile,format='ascii.ecsv',overwrite=False)
else:tbl=Table.read(catfile,format='ascii.ecsv')
cols=['ID','Tmag','Vmag','GAIAmag','gaiabp','gaiarp','Jmag','Hmag','Kmag','ebv','ra','dec','mass','rad','Teff','logg','plx','disposition','duplicate_id'];stars=tbl[cols].to_pandas();assert int(stars.ID.iloc[0])==tic;assert stars.ID.is_unique;assert np.isfinite(stars.Tmag).all(),'required TIC Tmag missing';assert float(stars.ra.iloc[0])==ra and float(stars.dec.iloc[0])==dec
x,y=wcs.all_world2pix(stars.ra.values,stars.dec.values,0);pix_coords=np.c_[x+refcol,y+refrow];assert np.all(np.isfinite(pix_coords));assert np.min(np.linalg.norm(ap-pix_coords[0],axis=1))<2
bg=Table.read(root/f'gaia-{tic}.csv',format='ascii.csv'); cnt=Table.read(root/f'gaia-count-{tic}.csv',format='ascii.csv');assert len(bg)>0 and len(cnt)==1 and int(cnt['n'][0])==len(bg)
class Job:
 def get_results(self):return bg
old1,old2=Gaia.launch_job,Gaia.launch_job_async
def actual_query_only(adql,**k):
 assert 'gaiadr3.gaia_source' in adql and str(ra) in adql and str(dec) in adql and 'phot_g_mean_mag < 21' in adql;return Job()
Gaia.launch_job=Gaia.launch_job_async=actual_query_only
try: fname=query_gaia_background(ra,dec,tic,verbose=1)
finally: Gaia.launch_job,Gaia.launch_job_async=old1,old2
assert fname and pathlib.Path(fname).stat().st_size>0
obj=target.__new__(target);obj.ID=tic;obj.mission='TESS';obj.sectors=np.array([sec]);obj.stars=stars;obj.pix_coords=[pix_coords];obj.trilegal_fname=fname;obj.trilegal_url=None;obj.background_population_source='gaia';c=SkyCoord(stars.ra.values,stars.dec.values,unit='deg');obj.stars['sep (arcsec)']=c[0].separation(c).arcsecond;obj.stars['PA (E of N)']=c[0].position_angle(c).degree
obj.estimate_stellar_params();obj.calc_depths(float(r['depth']),all_ap_pixels=[ap],dilution_corrected=True);obj.stars.to_csv('stars.csv',index=False);assert np.isfinite(obj.stars.fluxratio).all() and abs(obj.stars.fluxratio.sum()-1)<1e-8 and obj.stars.fluxratio.iloc[0]>0
print('INPUT',tic,'N',N,'native',len(t),'fold',len(coords),'bins',len(bx),'TIC',len(stars),'Gaia',len(bg),'aperture',len(ap),'target fraction',obj.stars.fluxratio.iloc[0],flush=True)
# Instrument MC integrands without changing original returned log marginal evidence.
orig=ml._log_mean_exp
for seed in [93731,93732]:
 np.random.seed(seed);start=time.monotonic();rec=[]
 def diagnostic(logw,*,N_total):
  val=orig(logw,N_total=N_total);finite=logw[np.isfinite(logw)]; caller=inspect.currentframe().f_back.f_code.co_name
  if finite.size and not np.isposinf(logw).any():
   shifted=finite-finite.max();z=logsumexp(shifted);ess=float(np.exp(2*z-logsumexp(2*shifted)));maxw=float(np.exp(-z))
  else:ess=float('nan');maxw=float('nan')
  rec.append([caller,N_total,len(finite),int(np.isnan(logw).sum()),int(np.isposinf(logw).sum()),int(np.isneginf(logw).sum()),float(val),ess,maxw]);return val
 ml._log_mean_exp=diagnostic
 try:obj.calc_probs(time=bx,flux_0=by,flux_err_0=float(np.mean(be)),P_orb=period,N=N,parallel=True,drop_scenario=[],flatpriors=False,exptime=120/86400,nsamples=20,dilution_corrected=True,verbose=0)
 finally:ml._log_mean_exp=orig
 pd.DataFrame(rec,columns=['caller','N','finite','nan','posinf','neginf','lnZ','ESS','max_weight']).to_csv(f'weights-{N}-{seed}.tsv',sep='\t',index=False)
 z=np.asarray(obj.lnZ);df=obj.probs.copy();df['lnZ']=z;df.to_csv(f'scenarios-{N}-{seed}.csv',index=False)
 assert not obj.FPP_degenerate and not np.isnan(z).any() and not np.isposinf(z).any() and np.isfinite(z).any(),'invalid scenario evidence'
 assert list(df.scenario.iloc[[0,3,9]])==['TP','PTP','DTP']
 s=z-np.max(z);total=logsumexp(s);false=np.ones(len(z),dtype=bool);false[[0,3,9]]=False;logf=logsumexp(s[false])-total;logp=logsumexp(s[~false])-total; lognf=logsumexp(s[15:])-total if len(s)>15 else -np.inf
 result={'tic':tic,'N':N,'seed':seed,'original_FPP':float(obj.FPP),'original_NFPP':float(obj.NFPP),'logFPP':float(logf),'logPlanet':float(logp),'logNFPP':float(lognf),'FPP_stable':float(np.exp(logf)),'NFPP_stable':float(np.exp(lognf)),'finite_evidence_underflow_count':int(np.sum((df.prob==0)&np.isfinite(z))),'zero_evidence_count':int(np.sum(np.isneginf(z))),'scenarios':len(z),'seconds':time.monotonic()-start,'mc_calls':len(rec)}
 print('RESULT',json.dumps(result,allow_nan=True),flush=True)
