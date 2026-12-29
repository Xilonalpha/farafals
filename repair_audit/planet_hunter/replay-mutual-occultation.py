#!/usr/bin/env python3
"""Known-geometry occultation injection into later TESS PDCSAP, not a discovery rule."""
import argparse
import csv
import hashlib
from pathlib import Path
from urllib.parse import urlencode
from urllib.request import urlopen
import numpy as np
from astropy.io import fits
from mutual_occultation import exposure_average, self_test

HERE = Path(__file__).resolve().parent
TICS={34068865,261135533}
EXPOSURE=120/86400


def diagnostic(t, flux, ferr, r, duration):
    rp=max(.02,r)
    rs=np.sqrt(75e-6)
    b=.25
    speed=2*np.sqrt(1-b*b)/duration
    # Deliberately controlled short-arc projected tracks, not system orbital parameters.
    primary=lambda x:(x*speed,b,rp)
    concealed=lambda x:(x*speed,b,rs)
    sideways=lambda x:(x*speed,b+rp,rs)
    disjoint=lambda x:(x*speed,b+rp+2*rs,rs)
    # Choose samples near mid-primary, so projected containment is not
    # confused with masking an entire temporal transit window.
    tt=np.asarray(t)
    curves={}
    for name,q in [('concealed',concealed),('partial',sideways),('disjoint',disjoint)]:
        one=np.array([exposure_average(x,EXPOSURE,[primary],nr=24,nt=8) for x in tt])
        two=np.array([exposure_average(x,EXPOSURE,[primary,q],nr=24,nt=8) for x in tt])
        weak=np.array([exposure_average(x,EXPOSURE,[q],nr=24,nt=8) for x in tt])
        geom=(two-one)/(1-one)
        fine=(exposure_average(0,EXPOSURE,[primary,q],nr=72,nt=24)-
            exposure_average(0,EXPOSURE,[primary],nr=72,nt=24))
        coarse=(exposure_average(0,EXPOSURE,[primary,q],nr=24,nt=8)-
            exposure_average(0,EXPOSURE,[primary],nr=24,nt=8))
        assert abs(fine-coarse)<1e-8
        norm=np.median(flux)
        injected=flux*(1-geom)
        # Regression on the paired counterfactual difference; not a detection on noisy standalone data.
        increase=(flux-injected)/norm
        w=1/(ferr/norm)**2
        scale=float(np.sum(w*geom*increase)/np.sum(w*geom**2)) if np.max(abs(geom))>1e-12 else None
        expected=float(np.sum(w*geom)/np.sum(w))*1e6
        additive=float(np.sum(w*weak)/np.sum(w))*1e6
        print(f'{name} rows={len(tt)} visible_increment_ppm={expected:.5f} '
              f'additive_prediction_ppm={additive:.5f} paired_scale={scale}')
        curves[name]=(scale,expected,additive)
    assert curves['concealed'][0] is None
    assert abs(curves['concealed'][1])<1e-8
    assert 0<curves['partial'][1]<curves['partial'][2]
    assert abs(curves['disjoint'][1]-curves['disjoint'][2])<1.
    for name in ('partial','disjoint'):
        assert abs(curves[name][0]-1.)<.02


def verify_hdus(hdus, raw):
    # Verify original on-disk bytes. Some Astropy versions rewrite unsigned
    # table metadata when checksumming cached BINTABLE/image representations.
    for hdu in hdus:
        info = hdu.fileinfo()
        begin = info['hdrLoc']
        end = info['datLoc'] + info['datSpan']
        if not (0 <= begin < end <= len(raw) and (end-begin)%2880 == 0 and 'CHECKSUM' in hdu.header):
            raise ValueError('Missing or invalid HDU checksum scope')
        val = int(np.frombuffer(raw, dtype='>u4', offset=begin, count=(end-begin)//4).sum(dtype=np.uint64))
        while val >> 32:
            val = (val & 0xffffffff) + (val >> 32)
        if val != 0xffffffff:
            raise ValueError('FITS byte-level checksum mismatch')


def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('data',type=Path)
    opts=parser.parse_args()
    opts.data.mkdir(parents=True,exist_ok=True)
    self_test()
    index={(int(x['tic']),int(x['sector'])):x for x in
           csv.DictReader(open(HERE/'orbit-refinement-products.tsv'),delimiter='\t') if x['cadence']=='120'}
    for r in csv.DictReader(open(HERE/'orbit-refinement-results.tsv'),delimiter='\t'):
        tic=int(r['TIC'])
        if tic not in TICS or r['cadence_s']!='120':
            continue
        s=int(r['validation_sector'])
        row=index[tic,s]
        file=opts.data/row['file']
        if not file.exists():
            url='https://mast.stsci.edu/api/v0.1/Download/file?'+urlencode({'uri':'mast:TESS/product/'+row['file']})
            body=urlopen(url,timeout=60).read(10*1024*1024+1)
            if hashlib.sha256(body).hexdigest()!=row['sha256']:
                raise ValueError('Unverified public product')
            file.write_bytes(body)
        raw = file.read_bytes()
        if hashlib.sha256(raw).hexdigest()!=row['sha256']:
            raise ValueError('Unverified FITS')
        with fits.open(file,checksum=False) as hdus:
            verify_hdus(hdus, raw)
            assert hdus[0].header['TICID']==tic and hdus[0].header['SECTOR']==s
            t,f,e,q=[np.array(hdus[1].data[k],dtype=np.float64) for k in ('TIME','PDCSAP_FLUX','PDCSAP_FLUX_ERR','QUALITY')]
        p=float(r['seed_period_days'])
        epoch=float(r['seed_epoch_BTJD'])
        duration=float(r['duration_h'])/24
        x=(t-epoch+p)%(2*p)-p
        good=(q==0)&np.isfinite(t)&np.isfinite(f)&np.isfinite(e)&(f>0)&(e>0)&(abs(x)<.1*duration)
        print(f'TIC={tic} sector={s} native_s=120')
        assert np.sum(good)>=30
        diagnostic(x[good],f[good],e[good],np.sqrt(float(r['depth_relative'])),duration)


if __name__=="__main__":
    main()
