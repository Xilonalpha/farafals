"""Recompute the nonnegative-blend weighted fit at the exact Kotlin-reported shape.

Run with: python3 verify-ogle-weighted-fit.py ORIGINAL_PHOT_DAT RUN_OUTPUT_DIR
This does not independently optimize the nonlinear shape or validate a FAP.
"""
import csv
import hashlib
import json
import math
from pathlib import Path
import sys

original, output = (Path(arg) for arg in sys.argv[1:])
fit = json.loads((output / "ogle-fit.json").read_text())
assert hashlib.sha256(original.read_bytes()).hexdigest() == fit["product_sha256"]
with (output / "ogle-residuals.csv").open(newline="") as stream:
    rows = list(csv.DictReader(stream))
times, flux, errors, predicted = (
    tuple(float(row[key]) for row in rows) for key in
    ("hjd", "observed_relative_flux", "measurement_error_relative_flux",
     "predicted_relative_flux")
)
u = [math.hypot(fit["impact"], (t - fit["peak_hjd"]) / fit["einstein_days"]) for t in times]
amplification = [(x*x + 2.0) / (x * math.sqrt(x*x + 4.0)) for x in u]
weights = [1.0 / e**2 for e in errors]

def mean(values):
    return math.fsum(w * value for w, value in zip(weights, values)) / math.fsum(weights)

a0, f0 = mean(amplification), mean(flux)
source = (
    math.fsum(w * (a-a0) * (f-f0) for w, a, f in zip(weights, amplification, flux))
    / math.fsum(w * (a-a0)**2 for w, a in zip(weights, amplification))
)
blend = f0 - source * a0
if blend < 0:
    blend = 0.0
    source = (
        math.fsum(w * a * f for w, a, f in zip(weights, amplification, flux))
        / math.fsum(w * a*a for w, a in zip(weights, amplification))
    )
assert source > 0
oracle = [source * a + blend for a in amplification]
chi = math.fsum(((f-p)/e)**2 for f, p, e in zip(flux, oracle, errors))
flat = math.fsum(((f-f0)/e)**2 for f, e in zip(flux, errors))
delta = max(abs(p - q) for p, q in zip(oracle, predicted))
assert math.isclose(chi, fit["chi2"], rel_tol=1e-12, abs_tol=1e-8)
assert math.isclose(flat, fit["flat_chi2"], rel_tol=1e-12, abs_tol=1e-7)
assert delta < 5e-14
print(f"rows={len(rows)} fit_chi2={chi:.15g} flat_chi2={flat:.15g} max_flux_error={delta:.6g}")
