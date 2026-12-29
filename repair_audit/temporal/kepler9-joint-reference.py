#!/usr/bin/env python3
"""Independent full design-matrix SVD, matching only the published-data diagnostics."""
import hashlib
from pathlib import Path
import re
import sys
import numpy as np

p = Path(sys.argv[1])
body = p.read_bytes()
assert hashlib.sha256(body).hexdigest() == "05bc4957df2e1cc5b6cf77a000c4bd2068ba784cc7f71d2b85c6b07b3c2fa411"
rows = []
for line in body.decode().splitlines():
    c = [x.strip() for x in line.split("\t")]
    if len(c) == 15 and c[1] == "377.01" and not c[6] and not int(c[13]) and not int(c[14]) and float(c[5]) > 0:
        rows.append((int(c[2]), float(c[4]), float(c[5])))
assert len(rows) == 64
epoch, data, err = np.array(sorted(rows)).T
center = np.average(epoch, weights=1/err**2)
x = epoch - center
primary = 19.246092388900173
t = primary * x
null = np.column_stack((np.ones_like(x), x))
def fit(a):
    beta, _, rank, _ = np.linalg.lstsq(a / err[:,None], data / err, rcond=None)
    assert rank == a.shape[1]
    return np.sum(((data - a @ beta) / err)**2), beta

null_chi, _ = fit(null)
start = max(3*primary, 5)
end = max(2.5*np.ptp(t), 2*start)
candidates = []
for period in np.geomspace(start, end, 81):
    wx = (2*np.pi / period) * t
    chi, coefficients = fit(np.column_stack((null, np.cos(wx), np.sin(wx))))
    candidates.append((chi,period,np.hypot(*coefficients[2:])))
chi, period, amplitude = min(candidates)
value = dict(period=period, amplitude=amplitude, delta=null_chi-chi, nullchi=null_chi)
if len(sys.argv) > 2:
    kotlin = {k:float(v) for k,v in re.findall(r"(\w+)=(-?[\d.Ee+\-]+)", Path(sys.argv[2]).read_text())}
    assert set(kotlin) == set(value)
    for k in value:
        assert np.isclose(kotlin[k], value[k], rtol=2e-8, atol=1e-8), (k,kotlin[k],value[k])
print(value)
