"""Fixed protocol: A-only, never reads B flux or catalog ephemerides."""
import sys, pathlib, time, csv, hashlib
import numpy as np
import astropy
from astropy.timeseries import BoxLeastSquares
assert astropy.__version__=='8.0.3'
root=pathlib.Path(sys.argv[1])
dur=np.array([20,40,80,160,320],float)/1440
with open(root/'nominees.tsv','w',buffering=1) as f,open(root/'preflight.tsv','w',buffering=1) as rec:
    fw=csv.writer(f,delimiter='\t',lineterminator='\n'); rw=csv.writer(rec,delimiter='\t',lineterminator='\n')
    fw.writerow('tic method period epoch duration_days depth error likelihood snr'.split())
    rw.writerow('tic rows trials estimated_cadence_visits phase_bins_max grid_sha256 elapsed_s complete'.split())
    for line in (root/'kotlin.tsv').read_text().splitlines():
        tic,n,nb,minimum,maximum,nk,*rest=line.split('\t')
        t,y,e=np.loadtxt(root/(tic+'.tsv')).T
        model=BoxLeastSquares(t,y,e)
        pgrid=model.autoperiod(dur,minimum_period=float(minimum),maximum_period=float(maximum),frequency_factor=1)
        pgrid=np.asarray(pgrid,dtype='<f8')
        sha=hashlib.sha256(pgrid.tobytes()).hexdigest()
        bins=int(np.ceil(pgrid.max()/dur.min()*10))
        estimate=len(t)*len(pgrid)
        print(tic,len(t),len(pgrid),estimate,bins,sha,flush=True)
        if rest[0] != "null":
            a=list(map(float,rest[:4])); fw.writerow([tic,'KOTLIN',*a,'NA','NA','NA'])
        if rest[5] != "null":
            b=list(map(float,rest[5:]));fw.writerow([tic,'JNI_SHORTLIST',*b])
        shortlist=np.loadtxt(root/(tic+'.periods'),ndmin=1)
        def select(periods):
            best=None
            for i in range(0,len(periods),4096):
                res=model.power(periods[i:i+4096],dur,objective='likelihood',method='fast',oversample=10)
                j=int(np.argmax(res.log_likelihood))
                cur=[float(x[j]) for x in (res.period,res.transit_time,res.duration,res.depth,res.depth_err,res.log_likelihood,res.depth_snr)]
                if best is None or cur[5]>best[5]:best=cur
            return best
        # The limit bounds this host diagnostic only. It never shrinks the grid or declares success.
        if len(shortlist): fw.writerow([tic,'FIXED_DUR_SHORTLIST',*select(shortlist)])
        if estimate>5_000_000_000:
            rw.writerow([tic,len(t),len(pgrid),estimate,bins,sha,0,False])
            continue
        start=time.monotonic(); winner=select(pgrid)
        rw.writerow([tic,len(t),len(pgrid),estimate,bins,sha,time.monotonic()-start,True])
        fw.writerow([tic,'FIXED_DUR_FULL',*winner])
