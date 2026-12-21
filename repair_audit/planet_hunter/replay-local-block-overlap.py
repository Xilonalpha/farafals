#!/usr/bin/env python3
"""Known-window research control, not a discovery rule or a FAP estimate."""
import argparse
import csv
import hashlib
from pathlib import Path
from urllib.parse import urlencode
from urllib.request import urlopen
import numpy as np
from astropy.io import fits

HERE = Path(__file__).resolve().parent
TICS = {34068865, 261135533, 410153553, 261136679}
EXPOSURE = 120 / 86400


def profile(t, epoch, period, duration):
    sub = t[:, None] + ((np.arange(16) + .5)/16 - .5)*EXPOSURE
    off = (sub - epoch + period/2) % period - period/2
    return np.clip((duration/2 - abs(off))/(.15*duration), 0, 1).mean(axis=1)


def robust_baseline(x, y, w):
    """Tukey bisquare iteratively reweighted local linear baseline on sidebands only."""
    p = np.ones(len(y))
    for _ in range(8):
        root = np.sqrt(p*w)
        X = np.column_stack((np.ones(len(x)), x))
        b, _, rank, _ = np.linalg.lstsq(X*root[:, None], y*root, rcond=None)
        if rank != 2:
            return None
        r = y-X@b
        mad = 1.4826*np.median(abs(r-np.median(r)))
        if mad <= 0:
            return b
        z = r/(4.685*mad)
        p = np.maximum(0., 1.-z*z)**2
    return b


def fit(t, flux, ferr, ep, period, duration, phase, injected):
    """Fit both depths on retained cadences; estimate precision across whole event clusters."""
    y = flux*(1-injected*profile(t,ep,2*period,.65*duration))
    center = ep + phase*period
    cycles = np.floor((t-ep)/period+.5).astype(np.int64)
    off = t-(ep+cycles*period)
    early, late = min(0.,phase*period),max(0.,phase*period)
    a = profile(t,ep,period,duration)
    b = profile(t,center,2*period,.65*duration)
    w = 1/ferr**2
    blocks = []
    exposed = outside = 0
    for k in np.unique(cycles):
        keep = (cycles == k) & (off >= max(-.45*period,early-4*duration)) & (off <= min(.45*period,late+4*duration))
        side = keep & ((off <= early-1.2*duration) | (off >= late+1.2*duration)) & (a == 0) & (b == 0)
        if min(np.sum(side & (off<early)),np.sum(side & (off>late))) < 5:
            continue
        model = robust_baseline(off[side]/duration,y[side],w[side])
        if model is None:
            continue
        event = keep & ((a > 0) | (b > 0))
        if np.sum(event) < 3:
            continue
        z = model[0] + model[1]*off[event]/duration
        if not np.all(np.isfinite(z) & (z > 0)):
            continue
        X = np.column_stack((a[event],b[event]))
        exposed += int(np.sum(b[event] > 0))
        outside += int(np.sum((b[event] > 0) & (a[event] == 0)))
        blocks.append((X, 1-y[event]/z, w[event]*z*z))
    if len(blocks) < 4:
        return None
    n = sum((x.T*ww)@x for x,_,ww in blocks)
    if np.linalg.matrix_rank(n) < 2:
        return None
    q = np.linalg.inv(n)
    beta = q @ sum((x.T*ww)@yy for x,yy,ww in blocks)
    meat = np.zeros((2,2))
    for x,yy,ww in blocks:
        score = (x.T*ww)@(yy-x@beta)
        meat += np.outer(score,score)
    # Cluster sandwich; descriptive only. Different event clusters need not be independent.
    scale = len(blocks)/(len(blocks)-1)
    se = np.sqrt(max(0,(q@meat@q)[1,1])*scale)
    return beta[1]*1e6, se*1e6, len(blocks), exposed, outside


def self_check():
    t = np.arange(.001, 14.,EXPOSURE)
    a = profile(t,1.0,1.0,.045)
    y = (1.+.001*t)*(1-.001*a)
    e = np.full(len(t),.0004)
    baseline = fit(t,y,e,1.0,1.0,.045,0.,0.)
    effect = fit(t,y,e,1.0,1.0,.045,0.,75e-6)
    assert baseline and effect and effect[3] > 0 and effect[4] == 0
    assert abs(baseline[0]) < 1e-6 and abs(effect[0]-75.) < .1
    assert fit(t[:10],y[:10],e[:10],1.0,1.0,.045,0.,0.) is None


def main():
    self_check()
    print("SYNTHETIC_KNOWN_TRUTH_AND_INSUFFICIENT_SUPPORT_PASS",flush=True)
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('data',type=Path)
    parser.add_argument('--self-test',action='store_true',help='Run only labeled offline numerical controls')
    p = parser.parse_args()
    if p.self_test:
        return
    p.data.mkdir(parents=True,exist_ok=True)
    file_index = {(int(r['tic']),int(r['sector'])):r for r in csv.DictReader(open(HERE/'orbit-refinement-products.tsv'),delimiter='\t') if r['cadence']=='120'}
    with open(HERE/'orbit-refinement-results.tsv') as f:
        for x in csv.DictReader(f,delimiter='\t'):
            tic = int(x['TIC'])
            if tic not in TICS or x['cadence_s']!='120':
                continue
            sector = int(x['validation_sector'])
            row = file_index[tic,sector]
            file = p.data/row['file']
            if not file.exists():
                url = 'https://mast.stsci.edu/api/v0.1/Download/file?'+urlencode({'uri':'mast:TESS/product/'+row['file']})
                body = urlopen(url,timeout=60).read(10*1024*1024+1)
                if hashlib.sha256(body).hexdigest()!=row['sha256']:
                    raise ValueError('Unexpected MAST response')
                file.write_bytes(body)
            if hashlib.sha256(file.read_bytes()).hexdigest()!=row['sha256']:
                raise ValueError('Unverified FITS')
            claim = float(x['seed_period_days']),float(x['seed_epoch_BTJD']),float(x['duration_h'])/24
            with fits.open(file,checksum=True) as hdus:
                assert hdus[0].header['TICID']==tic and hdus[0].header['SECTOR']==sector
                data=hdus[1].data
                t,y,e,q=(np.array(data[key],dtype=np.float64) for key in ('TIME','PDCSAP_FLUX','PDCSAP_FLUX_ERR','QUALITY'))
                valid=(q==0)&np.isfinite(t)&np.isfinite(y)&np.isfinite(e)&(y>0)&(e>0)
                t,y,e=t[valid],y[valid],e[valid]
                norm=np.median(y)
                y,e=y/norm,e/norm
            for phase in (0.,.20,-.20):
                base = fit(t,y,e,claim[1],claim[0],claim[2],phase,0.)
                weak = fit(t,y,e,claim[1],claim[0],claim[2],phase,75e-6)
                if base is None or weak is None:
                    print(f'{tic}\t{sector}\t{phase}\tINCOMPLETE')
                else:
                    print(f'{tic}\t{sector}\t{phase}\tbase_ppm={base[0]:.3f}\tincrement_ppm={weak[0]-base[0]:.3f}\tcluster_se_ppm={base[1]:.3f}\tblocks={base[2]}\tsupport={base[3]}\tout_of_primary={base[4]}')
if __name__ == '__main__':
    main()
