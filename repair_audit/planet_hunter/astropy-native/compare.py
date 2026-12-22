"""Compare the JNI calls with the installed upstream Python frontend, on identical A cadences."""
from pathlib import Path
import numpy as np
from astropy.timeseries import BoxLeastSquares
import astropy,sys
assert astropy.__version__=='8.0.3'
root=Path(sys.argv[1])
diffs=[]
for cohort in ('fresh','fourth'):
    for row in (root/(cohort+'.txt')).read_text().splitlines():
        tic,p,*rest=row.split('\t')
        period=float(p)
        t,y,dy=np.loadtxt(root/(tic+'.tsv')).T
        model=BoxLeastSquares(t,y,dy)
        z=model.power([period],np.arange(1,26)*period/256,objective='likelihood',method='fast',oversample=10)
        ref=np.array([z.transit_time[0],z.depth[0],z.depth_err[0],z.duration[0],z.log_likelihood[0],z.depth_snr[0]])
        native=np.array(rest[:6],float)
        diffs.append(abs(native-ref))
        np.testing.assert_allclose(native,ref,rtol=1e-10,atol=1e-12)
assert len(diffs)==228
print('period fits',len(diffs),'max absolute differences epoch depth error duration likelihood snr',np.max(diffs,axis=0))
