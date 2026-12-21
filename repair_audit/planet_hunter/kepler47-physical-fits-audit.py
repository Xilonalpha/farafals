#!/usr/bin/env python3
"""Check CADENCE coverage at frozen physical predictions, not a transit search."""
import argparse
import hashlib
import json
from pathlib import Path
import numpy as np

PINS = {
 '2012179063303':'cee0a70288e8c99cd8364ae9d23c0576b5af3af9e5a1c337fee8c77d647d991b',
 '2012277125453':'b45298246aa556ac95396ca784745455377736ef8f82125202a7aa5f9aae12f4',
 '2013011073258':'aca6ed9577584e6b4f56e68087254043739cfa9b49a8835aac88377681f055eb',
 '2013098041711':'e2d1bea355ac0da166fe0ced050c209ec796373373930631e931303154848bf6',
 '2013131215648':'32a7b2694d6f47f45f162b2f04edb0fce2de1bd63c5d25e0cead6fbe2ba8f21f',
}
BASE='https://archive.stsci.edu/pub/kepler/lightcurves/0100/010020423/'


def header(data, offset):
    result={}
    for i in range(offset,len(data)-79,80):
        card=data[i:i+80].decode('ascii')
        key=card[:8].strip()
        if key=='END':
            return result, ((i+80+2879)//2880)*2880
        if card[8:10]=='= ':
            value=card[10:].strip()
            result[key]=(value.split("'")[1].strip() if value.startswith("'")
                         else value.split('/')[0].strip())
    raise ValueError('missing FITS END')


def read(path, code, quarter, include_error=False):
    data=path.read_bytes()
    if hashlib.sha256(data).hexdigest()!=PINS[code]:
        raise ValueError(f'wrong official FITS pin: {path}')
    primary, start=header(data,0)
    h, rows=header(data,start)
    required=dict(KEPLERID='10020423',TIMESYS='TDB',BJDREFI='2454833',EXTNAME='LIGHTCURVE',
                  XTENSION='BINTABLE', TTYPE1='TIME',TFORM1='D',TTYPE8='PDCSAP_FLUX',TFORM8='E',
                  TTYPE9='PDCSAP_FLUX_ERR',TFORM9='E',TTYPE10='SAP_QUALITY',TFORM10='J')
    if primary['NAXIS']!='0' or int(primary['QUARTER'])!=quarter or any(h[k]!=v for k,v in required.items()):
        raise ValueError('unexpected Kepler FITS schema')
    if float(h['BJDREFF'])!=0 or [h[f'TFORM{i}'] for i in range(1,11)]!=['D','E','J','E','E','E','E','E','E','J']:
        raise ValueError('unexpected scalar formats or timing epoch')
    if any(float(h.get(f'TSCAL{i}',1))!=1 or float(h.get(f'TZERO{i}',0))!=0 for i in (1,8,9,10)):
        raise ValueError('unexpected FITS column scaling')
    dtype=np.dtype(dict(names=['t','f','e','q'],formats=['>f8','>f4','>f4','>i4'],
                        offsets=[0,32,36,40],itemsize=int(h['NAXIS1'])))
    r=np.frombuffer(data,dtype=dtype,count=int(h['NAXIS2']),offset=rows)
    good=(r['q']==0)&np.isfinite(r['t'])&np.isfinite(r['f'])&np.isfinite(r['e'])&(r['e']>0)
    if include_error:
        return r['t'][good]-167.,r['f'][good],r['e'][good],float(h['TIMEDEL'])
    return r['t'][good]-167.,r['f'][good],int(len(r)),int(good.sum())


def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('frozen_report',type=Path)
    parser.add_argument('fits_directory',type=Path)
    a=parser.parse_args()
    evidence=json.loads(a.frozen_report.read_text())
    frames={}
    receipts={}
    for quarter,(code,pin) in enumerate(PINS.items(),13):
        name=f'kplr010020423-{code}_llc.fits'
        t,f,count,good=read(a.fits_directory/name,code,quarter)
        frames[quarter]=t
        receipts[quarter]=dict(uri=BASE+name,sha256=pin, rows=count,valid_pdcsap=good,
                               first_bjd=float(min(t)),last_bjd=float(max(t)))
    audit={}
    for planet,data in evidence['results'].items():
        audit[planet]=[
            dict(prediction_bjd=x['t'], counts_by_quarter={q:int((np.abs(t-x['t'])<=.04).sum())
                                                        for q,t in frames.items()})
            for x in data['predictions'] if x['overlaps']]
    print(json.dumps(dict(receipts=receipts,frozen_cadence_coverage=audit,
                          interpretation='coverage only, +/-0.04 d, no timing fit or statistic'),indent=2))


if __name__=='__main__':
    main()
