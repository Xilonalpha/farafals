# Kepler-47: finite-exposure flux comparison on real holdout FITS

This is a chronologically separated, post-hoc diagnostic, not a blinded test or a production model. The geometric inputs (including dynamics) are from [Orosz et al. 2012, §1.9 and Table S6](https://arxiv.org/pdf/1208.5489#page=63); the flux data are the five exact Q13–Q17 Kepler/MAST products with SHA-256 pins in the accompanying receipt. Only data after BJD(TDB) − 2455000=1051 are scored. The program regenerates the frozen conjunction centers before reading flux and checks them against the earlier receipt. It never uses the later measured transit centers to recenter, change impact parameters, adjust amplitudes, or select windows.

The modeled decrement integrates annular sectors of a finite, linearly limb-darkened primary disk occulted by a finite opaque planet, diluted by the published stellar secondary-to-primary flux ratio. The kernel integrates over each FITS `TIMEDEL` (about 29.4 minutes; uniform cadence boxcar rather than the individual integration/readout sequence), following the finite-integration rationale in [Kipping 2010](https://doi.org/10.1111/j.1365-2966.2010.17242.x). Stellar eclipse intervals are rejected via the fixed binary geometry with a radius and finite-exposure safety margin; nearby modeled other-planet windows are not scored. A line in flux is estimated only on the fixed 0.65–1.5 day late-data sidebands for both hypotheses. Only ±0.5 day is scored. This fits a local background to the holdout, **not** to the in-transit measurements; it is not an end-to-end flux prediction for the whole quarter.

Eight fixed windows had sufficient central and sideband cadences; only seven sampled nonzero model decrement. At two Kepler-47 b windows the frozen template reduced the measurement-error-weighted residual square; at four it increased it; another window had no sampled modeled occultation. The single c window gave descriptive Δχ² ≈ +3261 (null minus model). This number is not a detection probability: correlated PDCSAP noise, parameter uncertainty, and baseline uncertainty are not modeled in this statistic. Maximum difference between 16- and 64-node exposure integrations was 0.227 ppm. Analytic circle-intersection, foreground, and exposure-straddling-contact controls pass. This does not rescue the recorded later b timing mismatches.

A search of the cited 2012 publication/Supplement found tabulated marginals but did not establish a public, exact Q1–Q12 joint posterior. Sampling the independently tabulated marginals would not recreate it. The model still relies on restricted three-body dynamics (finite radii, **not** finite gravitational planet masses), does not model spots, secondary transits, dilution uncertainty or limb-darkening uncertainty, and does not infer a 2012 joint orbital posterior. No Android execution, publication, or production feature activation follows from this audit.

## Reproduce

Obtain the five official FITS using the commands in [the physical forecast notes](KEPLER47_PHYSICAL_FORECAST.md). Verify with Python 3, NumPy 2.3.5 and SciPy 1.17.0, from this directory:

```sh
python kepler47-occultation-controls.py
OPENBLAS_NUM_THREADS=1 python kepler47-frozen-occultation.py \
  evidence/kepler47-physical-frozen-forecast.json /tmp/kepler47-fits
```

See [the executed receipt](evidence/kepler47-frozen-occultation.json). Raw FITS are not duplicated in the repository.
