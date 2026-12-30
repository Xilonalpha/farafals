import ast,hashlib,json,math,sys
from pathlib import Path
import numpy as np
here=Path(__file__).parent;p=Path(sys.argv[1]).resolve();H=lambda b:hashlib.sha256(b).hexdigest();source=p/'instrument-mask-dependence/audit_instrument_conditioning.py';raw=source.read_text();assert H(raw.encode())=='cfe3a7bbc97ca4237ed305d9ff112ff75b80d48963b0bc239bb04b1a16fedaa6'
exec(compile(raw[:raw.index('def corr(')],str(source),'exec'))
seeds=range(2026123100,2026123116);rows=[]
def norm(a):a=a-a.mean();return a/a.std()
def ks(a,b):
 c=np.sort(np.concatenate([a,b]));return float(np.max(np.abs(np.searchsorted(np.sort(a),c,'right')/len(a)-np.searchsorted(np.sort(b),c,'right')/len(b))))
def corr(a,b):
 a=a-a.mean();b=b-b.mean();d=np.linalg.norm(a)*np.linalg.norm(b);return float(a@b/d) if d>0 else None

def stats(z,err):return {'neg3':float(np.mean(z<=-3)),'pos3':float(np.mean(z>=3)),'skew':float(np.mean(z**3)),'kurtosis':float(np.mean(z**4)),'abs_error_corr':corr(np.abs(z),err)}
for sec in (97,98):
 a=products[('231717326',sec)];b=products[('259377017',sec)];x=a['data'];y=b['data'];c,i,j=np.intersect1d(x['CADENCENO'],y['CADENCENO'],assume_unique=True,return_indices=True);sel=a['good'][i]&b['good'][j]&a['keep'][i]&b['keep'][j];c,i,j=c[sel],i[sel],j[sel]
 for orbit,(lo,hi) in enumerate(ranges[sec],1):
  ix=np.flatnonzero((c>=lo)&(c<=hi)); blocks=np.split(ix,np.flatnonzero(np.diff(c[ix])!=1)+1)
  for run in blocks:
   if len(run)<90:continue
   n=len(run);assert np.all(np.diff(c[run])==1)
   for flux in ('SAP_FLUX','PDCSAP_FLUX'):
    error=flux+'_ERR';data=np.array([x[flux][i[run]],y[flux][j[run]]]);err=np.array([x[error][i[run]],y[error][j[run]]]);z=np.array([norm(v) for v in data]);F=np.fft.rfft(z,axis=1);cross=F[0]*np.conj(F[1]);powers=np.abs(F)**2;orig=[stats(z[k],err[k]) for k in range(2)];res=[]
    for seed in seeds:
     rng=np.random.default_rng(seed);phase=np.exp(1j*rng.uniform(-np.pi,np.pi,F.shape[1]));phase[0]=1
     if n%2==0:phase[-1]=1
     Y=np.fft.irfft(F*phase,n=n,axis=1);G=np.fft.rfft(Y,axis=1);newcross=G[0]*np.conj(G[1]);power=np.abs(G)**2
     cerror=float(np.linalg.norm(newcross-cross)/np.linalg.norm(cross));perror=float(np.linalg.norm(power-powers)/np.linalg.norm(powers));assert cerror<1e-12 and perror<1e-12
     # Direct circular covariance at representative lags, cross and auto; separate from FFT comparison.
     for lag in (0,1,7,30):
      for j0,j1 in ((0,0),(1,1),(0,1),(1,0)):
       assert abs(np.dot(z[j0],np.roll(z[j1],lag))-np.dot(Y[j0],np.roll(Y[j1],lag)))<1e-8*n
     sz=np.array([norm(v) for v in Y]);r=[stats(sz[k],err[k])|{'ks':ks(z[k],sz[k])} for k in range(2)]
     res.append({'cross_spectral_relative_error':cerror,'power_relative_error':perror,'star':r})
    rows.append({'sector':sec,'orbit':orbit,'samples':n,'channel':flux,'original':orig,'surrogates':res})
# Aggregate equal weight per observed segment/channel/star, not independent samples.
orig=[x for r in rows for x in r['original']];sim=[a for r in rows for s in r['surrogates'] for a in s['star']];
def aver(xs,key):return float(np.mean([x[key] for x in xs if x[key] is not None]))
# Compare observed skew, kurtosis to median across surrogate realizations for each same series.
comp=[]
for r in rows:
 for k in range(2):
  x=r['original'][k]; ss=[s['star'][k] for s in r['surrogates']];comp.append({'original_skew':x['skew'],'mean_surrogate_skew':aver(ss,'skew'),'original_kurtosis':x['kurtosis'],'mean_surrogate_kurtosis':aver(ss,'kurtosis'),'mean_KS':aver(ss,'ks'),'original_neg3':x['neg3'],'mean_surrogate_neg3':aver(ss,'neg3'),'original_pos3':x['pos3'],'mean_surrogate_pos3':aver(ss,'pos3')})
out={'scope':'FOURIER_SURROGATE_NONCALIBRATING_DIAGNOSTIC','segment_channel_groups':len(rows),'distinct_segments':len(rows)//2,'paired_cadences_once':sum(r['samples'] for r in rows if r['channel']=='PDCSAP_FLUX'),'surrogates':sum(len(r['surrogates']) for r in rows),'max_cross_spectrum_error':max(s['cross_spectral_relative_error'] for r in rows for s in r['surrogates']),'max_power_error':max(s['power_relative_error'] for r in rows for s in r['surrogates']),'mean_abs_observed_skew':float(np.mean([abs(x['original_skew']) for x in comp])),'mean_abs_surrogate_mean_skew':float(np.mean([abs(x['mean_surrogate_skew']) for x in comp])),'observed_mean_kurtosis':aver(comp,'original_kurtosis'),'surrogate_mean_kurtosis':aver(comp,'mean_surrogate_kurtosis'),'mean_KS':aver(comp,'mean_KS'),'observed_negative_3_tail':aver(comp,'original_neg3'),'surrogate_negative_3_tail':aver(comp,'mean_surrogate_neg3'),'observed_positive_3_tail':aver(comp,'original_pos3'),'surrogate_positive_3_tail':aver(comp,'mean_surrogate_pos3'),'FAP':None,'FPP':None,'NFPP':None,'rows':rows}
print(json.dumps(out,sort_keys=True,allow_nan=False,indent=2))
