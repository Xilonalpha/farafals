#!/usr/bin/env python3
"""Independent dense linear algebra for the pinned Holczer Kepler-9 b table."""
import hashlib
import json
from pathlib import Path
import numpy as np

root = Path(__file__).resolve().parents[2]
path = root / "app/src/test/resources/kepler9-cds-vizier-table3.tsv"
body = path.read_bytes()
digest = hashlib.sha256(body).hexdigest()
assert digest == "05bc4957df2e1cc5b6cf77a000c4bd2068ba784cc7f71d2b85c6b07b3c2fa411"
rows = []
all_rows = 0
for line in body.decode().splitlines():
    cols = list(map(str.strip, line.split("\t")))
    if len(cols) != 15 or cols[1] != "377.01":
        continue
    all_rows += 1
    _, _, n, t, oc, s, flag, *_, out, over = cols
    if not s or flag or int(out) or int(over) or float(s) <= 0:
        continue
    rows.append((int(n), float(t) + float(oc)/1440, float(s)/1440))
assert all_rows == 71 and len(rows) == 64
epoch, t, s = np.array(sorted(rows)).T
a = np.column_stack((np.ones_like(epoch), epoch))
aw = a / s[:, None]
beta, *_ = np.linalg.lstsq(aw, t/s, rcond=None)
cov0 = np.linalg.inv(aw.T @ aw)
center = np.average(epoch, weights=1/s**2)
j = np.array([[1., center], [0., 1.]])
covc = j @ cov0 @ j.T
e = t-a @ beta
adjacent = np.diff(epoch) == 1
print(json.dumps({
    "sha256": digest, "total_rows": all_rows, "clean_rows": len(rows),
    "period_days": beta[1], "time_epoch0_offset_days": beta[0],
    "cov_epoch0_time_period_days_squared": cov0.tolist(),
    "weighted_center_epoch": center, "time_at_center_offset_days": (j @ beta)[0],
    "cov_center_time_period_days_squared": covc.tolist(),
    "weighted_residual_sq_sum": np.sum((e/s)**2), "residual_dof": len(rows)-2,
    "residual_rms_minutes": 1440*np.sqrt(np.mean(e**2)),
    "median_supplied_error_minutes": 1440*np.median(s),
    "consecutive_pairs": int(np.count_nonzero(adjacent)),
    "residual_pair_pearson_descriptive_only": np.corrcoef(e[:-1][adjacent],e[1:][adjacent])[0,1],
}, indent=2))
