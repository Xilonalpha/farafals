"""Descriptive fixed-ephemeris original Astropy compute_stats plus published DR25 threshold proxy.
No B period, epoch or duration optimization; no FAP or new thresholds.
"""
import csv,json,sys,math,hashlib
import numpy as np
from pathlib import Path
from astropy.timeseries import BoxLeastSquares
D=Path(sys.argv[1])
sys.path.insert(0,str(D));import run
rows=json.loads((D/'result.json').read_text())
output=[]
for r in rows:
 if 'source' not in r:output.append(r);continue
 try:
  t,raw,err,f,rec=run.data(r,r['side']);assert rec['sha']==r['source']['sha']
  p=r['period'];ep=r['epoch'];dur=r['durationDays'];stats=BoxLeastSquares(t,f,dy=err).compute_stats(p,dur,ep)
  a=np.array(r['exo']);k=int(np.argmax(a[:,2]));amp,noise,ratio=map(float,a[k]);aDepth=r['nominee']['depth']*1e6
  bd,be=map(float,np.array(stats['depth'])*1e6)
  # DR25 original requires either of two distinct DV/ALT depth estimates;
  # only A blind and fixed sector depth available, so use separately and label proxy.
  def proxy(amp,ratio,depth):
   return bool(amp is not None and ratio is not None and ratio>50 and 5000<amp<depth and p<10)
  q=dict(tic=r['tic'],side=r['side'],label=r['class'],split=r['split'],period=p,epoch=ep,durationDays=dur,
         direct=r['referenceDirectMatch'],half=r['referenceHalfMatch'],double=r['referenceDoubleMatch'],sha=rec['sha'],
         aBlindDepthPpm=aDepth,currentFixedDepthPpm=bd,currentFixedDepthNominalErrorPpm=be,exoBestFactor=[.5,1,2][k],
         exoBestAmpPpm=amp,exoBestRatio=ratio,exoHalfNominalAmplitudePpm=float(a[0,0]),
         dr25ProxyExo_DepthA=proxy(amp,ratio,aDepth),dr25ProxyExo_DepthCurrent=proxy(amp,ratio,bd),
         dr25ProxyLEO_DepthA=proxy(r['leoAmpPpm'],r['leoRatio'],aDepth),dr25ProxyLEO_DepthCurrent=proxy(r['leoAmpPpm'],r['leoRatio'],bd),
         leoPublishedCriterion=r['leoPublishedFlag'],leoAmpPpm=r['leoAmpPpm'],leoRatio=r['leoRatio'],
         primaryOddPpm=float(stats['depth_odd'][0])*1e6,primaryEvenPpm=float(stats['depth_even'][0])*1e6,
         primaryOddNominalErrorPpm=float(stats['depth_odd'][1])*1e6,primaryEvenNominalErrorPpm=float(stats['depth_even'][1])*1e6,
         phaseHalfContrastPpm=float(stats['depth_phased'][0])*1e6,phaseHalfNominalErrorPpm=float(stats['depth_phased'][1])*1e6,
         sineFullCurveAmpPpm=float(stats['harmonic_amplitude'])*1e6,
         sineMinusTransitWhiteLogLikelihood=float(stats['harmonic_delta_log_likelihood']),
         observedTransitRows=int(np.sum(stats['per_transit_count'])),observedEventWindows=int(np.count_nonzero(stats['per_transit_count'])))
  q={k:(None if isinstance(v,float) and not math.isfinite(v) else v) for k,v in q.items()}
  output.append(q)
 except Exception as exc:output.append(dict(tic=r['tic'],side=r['side'],error=repr(exc)))
(D/'fixed-stats.json').write_text(json.dumps(output,indent=2)+'\n')
for r in output:
 print(r.get('tic'),r.get('side'),r.get('dr25ProxyExo_DepthA'),r.get('dr25ProxyLEO_DepthA'),r.get('currentFixedDepthPpm'),r.get('phaseHalfContrastPpm'),r.get('primaryOddPpm'),r.get('primaryEvenPpm'),r.get('sineMinusTransitWhiteLogLikelihood'))
