"""Independent benchmark for real, deep transits. No injection or FAP inference."""
import gzip, json, hashlib, subprocess, sys
from pathlib import Path
from concurrent.futures import ThreadPoolExecutor
from astropy.io import fits
from astropy.timeseries import BoxLeastSquares
import numpy as np
from scipy.ndimage import median_filter

def measure(entry):
    item=dict(entry)
    try:
        name=item['file']
        p=Path(name)
        if not p.exists():
            subprocess.run(['curl','-fsSL','--retry','1','--max-time','60','-o',name+'.part',
                'https://mast.stsci.edu/api/v0.1/Download/file?uri=mast%3ATESS%2Fproduct%2F'+name], check=True)
            Path(name+'.part').rename(p)
        item['sha256']=hashlib.sha256(p.read_bytes()).hexdigest()
        with fits.open(p) as f:
            raw=p.read_bytes()
            # Sum the original padded HDUs including header (SPOC can omit DATASUM).
            for hdu in f:
                a=hdu.fileinfo()
                segment=raw[a['hdrLoc']:a['datLoc']+a['datSpan']]
                if 'CHECKSUM' not in hdu.header or int(np.frombuffer(segment,dtype='>u4').sum(dtype=np.uint64))%4294967295:
                    raise ValueError('HDU checksum')
            if f[0].header['TICID']!=int(item['tic_id'].split()[1]) or f[0].header['SECTOR']!=int(name.split('-')[1][1:]):
                raise ValueError('identity')
            if f[1].header['TIMESYS']!='TDB' or abs(f[1].header['TIMEDEL']*86400-120)>.5:
                raise ValueError('time')
            a=f[1].data
            mask=(a['QUALITY']==0)&np.isfinite(a['TIME'])&np.isfinite(a['PDCSAP_FLUX'])&(a['PDCSAP_FLUX']>0)
            t=a['TIME'][mask].astype(float)
            flux=a['PDCSAP_FLUX'][mask].astype(float)
        # One-day median per segment. Same search grid for all stars.
        y=np.empty_like(flux)
        for ix in np.split(np.arange(len(t)),np.flatnonzero(np.diff(t)>.03)+1):
            y[ix]=flux[ix]/median_filter(flux[ix],size=min(721,len(ix)//2*2+1),mode='nearest')
        model=BoxLeastSquares(t,y)
        result=model.power(1/np.linspace(1/6,2,9000),np.arange(1,6)/24)
        period=float(result.period[np.argmax(result.power)])
        item.update(n=len(t),period=period,relative_error=abs(period/item['pl_orbper']-1))
    except Exception as e:
        item['error']=str(e)[:160]
    return item

if __name__=='__main__':
    with ThreadPoolExecutor(3) as pool:
        for record in pool.map(measure,json.load(open(sys.argv[1]))):
            print(json.dumps(record,allow_nan=False),flush=True)
