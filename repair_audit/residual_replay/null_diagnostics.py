"""Diagnostic features, not a certificate of a noise-only null.
Input CSV: btjd,residual. Residuals must be zero-centred fractional flux.
"""
import csv
import json
import math
import statistics as st
import sys

def diagnostics(times, residuals):
    if len(times) != len(residuals) or len(times) < 40:
        raise ValueError("Insufficient paired cadences")
    if not all(math.isfinite(x) for x in times+residuals):
        raise ValueError("Nonfinite cadence")
    gaps = [b-a for a,b in zip(times,times[1:])]
    if min(gaps) <= 0:
        raise ValueError("Nonmonotonic timestamps")
    cadence = st.median(gaps)
    center = st.median(residuals)
    mad = st.median(abs(x-center) for x in residuals)
    if mad <= 0:
        raise ValueError("Degenerate robust scale")
    scale = 1.4826*mad
    z = [(x-center)/scale for x in residuals]
    segments = [0]
    for gap in gaps:
        segments.append(segments[-1]+int(gap>1.5*cadence))
    lag_stats = []
    for lag in (1,2,4,8,16,32):
        pairs = [(z[i],z[i+lag]) for i in range(len(z)-lag)
                 if segments[i]==segments[i+lag]
                 and abs(times[i+lag]-times[i]-lag*cadence)<=0.25*lag*cadence]
        corr = None
        if len(pairs)>=20:
            a,b = zip(*pairs)
            if st.pstdev(a)>0 and st.pstdev(b)>0:
                corr = st.correlation(a,b)
        lag_stats.append(dict(lag_days=lag*cadence,pairs=len(pairs),correlation=corr))
    return dict(cadences=len(z),median_cadence_days=cadence,segments=segments[-1]+1,
                median_residual=center,robust_sigma=scale,
                tail_fraction_3sigma=sum(abs(x)>3 for x in z)/len(z),
                lag_diagnostics=lag_stats,calibrated_fap=False)

if __name__=="__main__":
    with open(sys.argv[1]) as f:
        rows=list(csv.DictReader(f))
    print(json.dumps(diagnostics([float(r["btjd"]) for r in rows],
                                 [float(r["residual"]) for r in rows]),allow_nan=False))
