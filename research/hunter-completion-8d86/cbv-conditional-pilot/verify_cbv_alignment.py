#!/usr/bin/env python3
"""Independent CFITSIO column readback and spacecraft-time alignment; no model fit."""
import argparse
import ctypes as C
import json
from pathlib import Path
import numpy as np
if not __debug__: raise RuntimeError("Assertions required")
from check_cbv_predictive import HERE, ORIGINAL, hdus, table


def verify(path,values,columns):
    l=C.CDLL('libcfitsio.so.10');st=C.c_int();f=C.c_void_p();typ=C.c_int()
    l.ffopen(C.byref(f),str(path).encode(),0,C.byref(st));l.ffmahd(f,2,C.byref(typ),C.byref(st));assert st.value==0
    l.ffgcv.argtypes=[C.c_void_p,C.c_int,C.c_int,C.c_longlong,C.c_longlong,C.c_longlong,C.c_void_p,C.c_void_p,C.POINTER(C.c_int),C.POINTER(C.c_int)]
    counts={}
    try:
        for col,name,ctype,nptype in columns:
            output=np.empty(len(values),dtype=nptype);anynul=C.c_int()
            l.ffgcv(f,ctype,col,1,1,len(values),None,C.c_void_p(output.ctypes.data),C.byref(anynul),C.byref(st));assert st.value==0
            expected=values[name].astype(nptype)
            if np.issubdtype(output.dtype,np.floating):assert np.array_equal(output,expected,equal_nan=True)
            else:assert np.array_equal(output,expected)
            counts[name]=len(output)
    finally:l.ffclos(f,C.byref(st))
    assert st.value==0
    return counts


def main():
    p=argparse.ArgumentParser();p.add_argument('root',type=Path);args=p.parse_args();rows=[]
    for sec,(lsha,name,csha,cam,ccd) in ORIGINAL.items():
        lcpath=args.root/'fits'/(lsha+'.fits');cbvpath=HERE/name
        b,h=hdus(lcpath,lsha);v,c=hdus(cbvpath,csha)
        a=table(b,h[1][0],h[1][1]);z=table(v,c[1][0],c[1][1]);assert 'CADENCENO' in a.dtype.names
        counts=verify(cbvpath,z,[(1,'TIME',82,np.float64),(2,'CADENCENO',31,np.int32)]+[(3+j,'VECTOR_'+str(j),42,np.float32) for j in range(1,5)])
        lc_count=verify(lcpath,a,[(1,'TIME',82,np.float64),(2,'TIMECORR',42,np.float32),(3,'CADENCENO',31,np.int32)])
        mask=(a['QUALITY']==0)&np.isfinite(a['TIME'])&np.isfinite(a['PDCSAP_FLUX'])&np.isfinite(a['PDCSAP_FLUX_ERR'])&(a['PDCSAP_FLUX_ERR']>0);a=a[mask]
        idx=np.searchsorted(z['CADENCENO'],a['CADENCENO']);assert np.array_equal(a['CADENCENO'],z['CADENCENO'][idx])
        naive=(a['TIME']-z['TIME'][idx])*86400;corrected=(a['TIME']-a['TIMECORR']-z['TIME'][idx])*86400
        assert np.max(np.abs(corrected))<1e-6
        rows.append({'sector':sec,'matched_accepted_cadences':len(a),'cbv_cfitsio_columns_exact':counts,'lc_cfitsio_columns_exact':lc_count,'unaltered_time_difference_seconds':[float(naive.min()),float(naive.max())],'subtract_lc_timecorr_difference_seconds':[float(corrected.min()),float(corrected.max())]})
    print(json.dumps({'scope':'READBACK_AND_CADENCE_IDENTITY_ONLY','rows':rows},sort_keys=True,indent=2))
if __name__=='__main__':main()
