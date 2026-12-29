# Kepler-47 physical forecast: frozen Q1–Q12, not approved for production

**Result: the point-estimate forecast did not meet measured timing precision.** Using only the 2012 two-planet solution, five later Kepler-47 b events associate with an independently predicted geometric transit, but arrive 151–357 minutes before the forecast. The one available later c event arrives 30.3 minutes after the forecast. All six differences exceed the published single-event timing uncertainty; this comparison does not account for a joint physical posterior and is not a calibrated rejection test. The finer solver/root scan changes candidate times by at most 0.067 minute. There is no late-time shift, refit, or injection of the 2019 ephemeris.

## Inputs and physics

- [Orosz et al. 2012, Science, supplement §1.9 and Table S6](https://arxiv.org/pdf/1208.5489#page=63): 2012 best-fit osculating planet geometry, binary mass/orbit, stellar density, and radius ratio. The associated photodynamical model fit Q1–Q12 (§1.9.2), not Q13–Q17. [MAST’s quarter table](https://archive.stsci.edu/missions-and-data/kepler/field) places the Q12 end at MJD 56014.52273 UTC. A conservative holdout begins at BJD(TDB) − 2455000 = 1051. This discards early Q13 data but prevents any UTC/TDB boundary ambiguity.
- [Orosz et al. 2019, AJ, §3 and Table 2](https://arxiv.org/pdf/1904.07255#page=43): fixed, separately published later transit times (reusing the same mission but nonoverlapping observation epochs). Its all-data modeled timing column is **never** read. The later published timing measurements are not newly extracted by this script.
- A Keplerian binary drives a massless test planet with Newtonian accelerations from both stars, using an adaptive DOP853 integrator. Forecasts are geometric front-side minima of squared projected distance to star A; disk radii distinguish transits from distant minima. The phase conversion f+omega=pi/2 uses an edge-on approximation when reconstructing the tabulated barycentric-conjunction parameter. Independent analytic controls check circular phase, velocity, energy, the zero-secondary-mass limit and a deliberately rejected FITS pin. The second solver pass tightens tolerance and halves the root scan interval; it confirms these roots, not all conceivable grazing geometries.
- One-at-a-time parameter shifts use widths rounded from the published marginal errors. The output shows direction-specific changes or unpaired roots, not a posterior, extrapolation interval, false-alarm probability, or their sum. The exact joint 2012 posterior, covariance, and fitted trajectories were not reconstructed from the rounded table. The 2019 finite-mass third planet cannot be introduced as a frozen 2012 input. Neglected terms include interactions between planets, eclipse/light-travel corrections, and light-curve exposure integration, limb darkening, third light and star spots. The result is a physical forecast component, **not a complete photodynamical fit or independent photometric validation**.
- A separate reader verifies all five official Q13–Q17 MAST long-cadence FITS files, stored externally and individually SHA-256 pinned. It reports per-quarter quality-zero finite PDCSAP flux/error coverage within a fixed ±0.04 d around predicted physical geometric centers only. These cadence counts establish data availability, not a detection or fit, and no flux is used to change a prediction. Coverage is not an exhaustive disposition of predictions outside published measured timing windows.

## Reproduce

From this directory, with Python 3, NumPy 2.3.5 and SciPy 1.17.0:

```sh
python kepler47-physical-controls.py
OPENBLAS_NUM_THREADS=1 python kepler47-physical-replay.py kepler47-2019-transits.tsv --sensitivity > /tmp/kepler47-frozen.json
mkdir -p /tmp/kepler47-fits
for stamp in 2012179063303 2012277125453 2013011073258 2013098041711 2013131215648; do
    filename="kplr010020423-${stamp}_llc.fits"
    curl -fLSs "https://archive.stsci.edu/pub/kepler/lightcurves/0100/010020423/${filename}" -o "/tmp/kepler47-fits/${filename}"
done
python kepler47-physical-fits-audit.py /tmp/kepler47-frozen.json /tmp/kepler47-fits
```

This standalone availability and physical-replay audit does not change or validate an Android production entry point. Production circumbinary photodynamics remains disabled. The remaining validation is a preregistered early-only raw-photometry/RV fit including finite planet masses, joint uncertainty, occultation and exposure integration, followed by scored later light curves with no retrospective adjustment.
