#!/usr/bin/env python3
"""Independent, fixed-window TOI-2180 S19 photometry check; no period fit."""
import argparse
import hashlib
import json
from pathlib import Path
import subprocess

from astropy.io import fits
import numpy as np

NAME = "tess2019331140908-s0019-0000000298663873-0164-s_lc.fits"
URI = f"https://mast.stsci.edu/api/v0.1/Download/file/?uri=mast%3ATESS%2Fproduct%2F{NAME}"
SHA = "c104ba8140e502711f6cce35a4832045609283d88498fe137e89f0ea5786b8ad"
EPOCH_BTJD = 2458830.7652 - 2457000.0
DURATION_DAYS = 1.0040

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("fits_path", type=Path)
args = parser.parse_args()
p = args.fits_path
if not p.exists():
    subprocess.run(["curl", "--proto", "=https", "-fsSL", "--max-time", "90", URI, "-o", str(p)], check=True)
if hashlib.sha256(p.read_bytes()).hexdigest() != SHA:
    raise ValueError("Pinned public MAST product SHA-256 mismatch")

with fits.open(p, mode="readonly", checksum=True) as hdus:
    head = hdus[1].header
    assert (hdus[0].header["TICID"], hdus[0].header["SECTOR"]) == (298663873, 19)
    assert (head["BJDREFI"], head["BJDREFF"], head["TIMESYS"], head["TIMEUNIT"]) == (2457000, 0.0, "TDB", "d")
    table = hdus[1].data
    time = table["TIME"]
    flux = table["PDCSAP_FLUX"].astype(float)
    ok = np.isfinite(time) & np.isfinite(flux) & (table["QUALITY"] == 0)
    # Use the published epoch and duration only to specify fixed photometric windows.
    offset = time[ok] - EPOCH_BTJD
    y = flux[ok]
    core = np.abs(offset) <= 0.25 * DURATION_DAYS
    left = (offset >= -2 * DURATION_DAYS) & (offset <= -DURATION_DAYS)
    right = (offset >= DURATION_DAYS) & (offset <= 2 * DURATION_DAYS)
    assert np.any(core) and np.any(left) and np.any(right)
    baseline = float(np.median(y[left | right]))
    core_flux = float(np.median(y[core]))
    assert baseline > 0.0 and 0 < core_flux < baseline
    print(json.dumps({
        "uri": URI, "sha256": SHA, "tic": 298663873, "sector": 19,
        "bjd_reference_tdb_days": head["BJDREFI"] + head["BJDREFF"],
        "nominal_cadence_seconds": head["TIMEDEL"] * 86400.0,
        "n_fits_rows": len(time), "n_quality_zero_finite": int(ok.sum()),
        "fixed_epoch_btjd": EPOCH_BTJD, "fixed_duration_days": DURATION_DAYS,
        "n_core": int(core.sum()), "n_left": int(left.sum()), "n_right": int(right.sum()),
        "median_core_flux": core_flux, "median_shoulder_flux": baseline,
        "descriptive_relative_depth_ppm": (1.0 - core_flux / baseline) * 1_000_000.0,
        "classification": "fixed_window_photometry_crosscheck_not_period_fit"
    }, indent=2))
