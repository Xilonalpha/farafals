"""Locate the actual control hit, without changing Hunter or refitting B.
Use only the pinned public target; compare with same-sector NASA TCE metadata
as post-detection timing evidence, not causal identification or calibration.
"""
from audit_pairs import fits,flatten,sector,H
import numpy as np,json,pathlib,sys,math
if not __debug__: raise RuntimeError('Assertions required')
root=pathlib.Path(sys.argv[1]); src=pathlib.Path(sys.argv[2]); manifest_bytes=(src/'input-manifest.json').read_bytes();assert H(manifest_bytes)=='159d068440f72e6d0450165ca85b02ef25b6659daa785b857e953af29e88c82f';pins={q['name']:q['sha256'] for q in json.loads(manifest_bytes)['source_rows']};rec=json.loads((root/'terminal-receipt.json').read_text()); assert rec['tic']==259377017 and rec['workerScientificDecision']=='hunter1|B_CONTROL_ALERT'
p=next(q for q in rec['verifiedProducts'] if q['lane']=='FITS_B');x,_=fits([str(rec['tic']),str(p['sector']),p['sha256'],str(root/'fits'/(p['sha256']+'.fits'))]);t,y,s=flatten(x,None)
rev=next(q['diagnostic'] for q in [json.loads(p.read_text()) for p in root.glob('reviews/*/*.json')] if 'alternateRankOutcomes' in q['diagnostic']);box=rev['dominantTrial']; period=box['trialPeriodDays']; depth=box['depthPpm']; h=box['durationHours']; phase=.75;epoch=box['epochBtjd']+phase*period;u=(t-epoch)/period; n=np.floor(u+.5);half=h/(48*period);inside=(u-n>=-half)&(u-n<half);out=~inside
middle=lambda a:np.partition(a,len(a)//2)[len(a)//2]
base=middle(y[out]);noise=1.4826*middle(np.abs(y[out]-base));dev=np.clip(y-base,-4*noise,4*noise);step=np.diff(t);pairs=out[:-1]&out[1:]&(step<=2*np.median(step));U,V=dev[:-1][pairs],dev[1:][pairs];power=np.sum(U*U+V*V);rho=np.clip(np.sum(2*U*V)/power,0,1) if power>0 and len(U)>=20 else 0
rows=[]
for j in np.unique(n[inside]):
 sel=inside&(n==j);m=int(sel.sum());
 if m<2:continue
 lags=np.arange(1,m);corr=1+2*np.sum((1-lags/m)*np.power(rho,lags));drop=base-y[sel];sigma=s[sel];threshold=np.maximum(2*sigma,.25*depth/1e6*(1+base));var=np.sum(np.maximum(sigma,noise)**2);z=float(drop.sum()/np.sqrt(var*corr));strong=int((drop>=threshold).sum());hit=strong>=2 and z>=3
 rows.append(dict(center_btjd=float(epoch+j*period),native_cadences=m,mean_depth_ppm=float(drop.mean()*1e6),strong_points=strong,diagnostic_snr=z,supported=bool(hit)))
assert len(rows)==8 and sum(r['supported'] for r in rows)==1
assert sector((t,y,s),dict(periodDays=period,epochBtjd=box['epochBtjd'],durationHours=h,depthPpm=depth),phase)==(8,1)
hit=next(q for q in rows if q['supported']); matches=[]
for file in sorted(list(src.glob('s0097-s0097-tce*.json'))+list(src.glob('s0098-s0098-tce*.json'))):
 assert H(file.read_bytes())==pins[file.name]
 v=json.loads(file.read_text())['DV Data Header'];assert v['TICID']==rec['tic'] and v['SECTORS'] in ('s0097-s0097','s0098-s0098') and v['TIMESYS']=='TDB' and v['BJDREFI']==2457000
 center=hit['center_btjd'];p=v['TPERIOD'];e=v['TEPOCH'];near=e+round((center-e)/p)*p;delta=abs(near-center)*1440;halfwidth=(h+v['TDUR'])*30
 sel=inside&(n==round((center-epoch)/period)); expected=(np.abs(t-near)<=v['TDUR']/48); strong=(base-y>=np.maximum(2*s,.25*depth/1e6*(1+base)))
 matches.append(dict(tce=v['EXTNAME'],source_sectors=v['SECTORS'],sector_a_only_metadata=v['SECTORS']=='s0097-s0097',sha256=H(file.read_bytes()),period_days=p,epoch_btjd=e,duration_hours=v['TDUR'],official_depth_ppm=v['TDEPTH'],nearest_center_btjd=near,offset_minutes=delta,nominal_overlap=delta<=halfwidth,overlap_limit_minutes=halfwidth,overlapping_control_cadences=int((sel&expected).sum()),strong_control_cadences_overlapping=int((sel&expected&strong).sum())))

print(json.dumps(dict(scope='POST_DETECTION_FIXED_CLOCK_CONTROL_EVENT_TIMING_ONLY_NOT_SOURCE_IDENTIFICATION_OR_FAP',center_btjd=hit['center_btjd'],control_phase=phase,control_events=rows,conditional_noise_ppm=float(noise*1e6),conditional_rho=float(rho),official_tce_timing_A_only_and_B_posthoc=matches,calibrationEligible=False),indent=2,allow_nan=False))
