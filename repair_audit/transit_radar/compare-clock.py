"""Independent Astropy/ERFA geocentric comparison (not an error guarantee)."""
import sys
from collections import defaultdict

from astropy.coordinates import EarthLocation, SkyCoord
from astropy.time import Time
import astropy.units as u
from astropy.utils import iers
import numpy as np

iers.conf.auto_download = False
groups = defaultdict(list)
for row in sys.stdin:
    target, utc, ra, dec, approx = row.rstrip().split("\t")
    groups[(target, float(ra), float(dec))].append((utc.removesuffix("Z"), float(approx)))
assert len(groups) == 3 and all(len(rows) == 365 for rows in groups.values())
for (target, ra, dec), rows in groups.items():
    utc, approx = list(zip(*rows))
    clock = Time(list(utc), scale="utc", location=EarthLocation.from_geocentric(0, 0, 0, unit=u.m))
    target_coord = SkyCoord(ra=ra * u.deg, dec=dec * u.deg, frame="icrs")
    correction = clock.light_travel_time(target_coord, kind="barycentric", ephemeris="builtin")
    btjd = (clock.tdb.jd1 - 2457000) + clock.tdb.jd2 + correction.to_value("jd")
    delta_secs = (np.array(approx) - btjd) * 86400
    print(f"{target}: n={len(rows)}, median_abs_s={np.median(np.abs(delta_secs)):.3f}, "
          f"max_abs_s={np.max(np.abs(delta_secs)):.3f}")
