#!/usr/bin/env python3
"""Independent cross-check of the *formula* used by AstrometryEngine for light time.

This uses JPL Horizons DE441, Earth-center (399) relative to solar-system
barycenter (0), geometric ICRF vectors. It is not a Kotlin test or observation
nor an across-sky accuracy guarantee. Project known catalog directions.
"""
import csv
import hashlib
import json
import math
from urllib.parse import urlencode
from urllib.request import urlopen

epoch = [2459950.5, 2460310.5, 2460676.5]
targets = {
    "WASP-126": (63.374706, -69.2265926),
    "TOI-700": (97.0957165, -65.5786149),
    "WASP-18": (24.3544618, -45.6777937),
}
api = "https://ssd.jpl.nasa.gov/api/horizons.api"
query = dict(format="json", COMMAND="'399'", CENTER="'500@0'", EPHEM_TYPE="'VECTORS'", REF_PLANE="'FRAME'",
             TLIST=",".join(map(str, epoch)), OUT_UNITS="'AU-D'", CSV_FORMAT="'YES'", VEC_TABLE="'2'")
url = api + "?" + urlencode(query)
response = urlopen(url, timeout=30).read()
result = json.loads(response)["result"]
assert "Solar System Barycenter (0)" in result and "Reference frame : ICRF" in result
assert "Target body name: Earth (399)" in result and "DE441" in result
rows = list(csv.reader(result.split("$$SOE")[1].split("$$EOE")[0].strip().splitlines()))
assert [float(row[0]) for row in rows] == epoch
print("Horizons request:", url, "response SHA-256:", hashlib.sha256(response).hexdigest())
differences = []
for row in rows:
    jd = float(row[0])
    x, y, z = (float(v) for v in row[2:5])
    d = jd - 2451545.0
    g = math.radians((357.52911 + 0.98560028 * d) % 360.0)
    sun_lon = math.radians((280.46646 + 0.98564736 * d) % 360.0 + 1.914602 * math.sin(g) + 0.019993 * math.sin(2*g))
    r_sun = 1.00014 - 0.01671 * math.cos(g) - 0.00014 * math.cos(2*g)
    eps = math.radians(23.4392911)
    # Rotate the Kotlin formula's Earth-relative heliocentric vector into ICRF axes,
    # then compare its Roemer term with the independent JPL position.
    hx = -r_sun * math.cos(sun_lon)
    hy = -r_sun * math.sin(sun_lon) * math.cos(eps)
    hz = -r_sun * math.sin(sun_lon) * math.sin(eps)
    for name, (ra, dec) in targets.items():
        ra, dec = map(math.radians, (ra, dec))
        a, b, c = math.cos(ra)*math.cos(dec), math.sin(ra)*math.cos(dec), math.sin(dec)
        exact = 499.004783836*(x*a+y*b+z*c)
        approx = 499.004783836*(hx*a+hy*b+hz*c)
        differences.append(abs(approx-exact))
        print(f"{jd:.1f} {name:8} heliocentric approximation = {approx:10.4f} s, JPL barycentric = {exact:10.4f} s, delta = {approx-exact:+.4f} s")
print(f"Largest sampled absolute discrepancy: {max(differences):.4f} s")
assert max(differences) > 0.01, "control no longer distinguishes the old accuracy assertion"
