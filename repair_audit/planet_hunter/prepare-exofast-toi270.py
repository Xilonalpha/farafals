#!/usr/bin/env python3
"""Provenance-checked TOI-270 input conversion only; does not execute EXOFASTv2."""
import argparse
import hashlib
import json
from pathlib import Path
import numpy as np
from kepler47_import import load

baseline=load('replay-toi270-frozen-shapes')


def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('data',type=Path)
    parser.add_argument('output',type=Path)
    p=parser.parse_args()
    p.output.mkdir(parents=True,exist_ok=True)
    records={}
    for s,(name,sha) in baseline.PRODUCTS.items():
        t,f,e=baseline.load(p.data,s,name,sha)
        norm=float(np.median(f))
        out=p.output/f'TOI-270.TESS.S{s}.120s.dat'
        np.savetxt(out,np.c_[t+2457000.,f/norm,e/norm],fmt=['%.12f','%.15g','%.15g'])
        round_trip=np.loadtxt(out)
        assert np.allclose(round_trip[:,0],t+2457000.,rtol=0,atol=5e-10)
        assert np.allclose(round_trip[:,1:],np.c_[f/norm,e/norm],rtol=5e-14,atol=0)
        records[s]=dict(product=name,fits_sha256=sha,rows=len(t),normalization=norm,
                        output=out.name,table_sha256=hashlib.sha256(out.read_bytes()).hexdigest())
    print(json.dumps(dict(status='only prepared; EXOFASTv2 not run',
                          columns=['BJD_TDB','relative_flux','relative_flux_error'],
                          records=records),indent=2))


if __name__=='__main__':
    main()
