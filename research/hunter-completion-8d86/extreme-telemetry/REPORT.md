# Physical context of the failed held-out noise generator

The original real TESS LC products include measured aperture flux, background, centroid and position-correction columns (see the [official MAST light-curve material](https://spacetelescope.github.io/mast_notebooks/notebooks/TESS/beginner_tour_lc_tp/beginner_tour_lc_tp.html) and [NASA product tutorial](https://heasarc.gsfc.nasa.gov/docs/tess/LightCurveFile-Object-Tutorial.html)). [Kunimoto et al.](https://arxiv.org/abs/2301.01900) document instrumental gap-edge and other false-alarm mechanisms. Neither the presence of positive flux nor a centroid shift alone identifies the origin of an excursion.

PLAN.json froze the exact 16 extrema from the previous predictive pilot (all four durations, two signs, both sectors), before examining their time-local telemetry. All original FITS digests, primary target identity, timing headers and used embedded checksums were verified. Independent CFITSIO versus binary table parser matched 614,832 values in 16 original columns across both products; the 26,533 accepted times/fluxes/errors matched the previously pinned raw arrays exactly. All 16 extrema independently reproduced. The follow-up support description evaluates **all** equal-duration contiguous windows, explicitly posthoc, with no significance claim. Both scripts reproduce byte-identical result outputs.

**The central finding is a violation of empirical pointing-regime overlap.**

| Sector | 0.5h, 1h, 2h, 4h held-out windows | Inside joint training position-correction median range | Inside joint measured-centroid median range |
|---|---:|---:|---:|
| S10 | 26,229 | 0 | 0 |
| S11 | 21,491 | 0 | 0 |

All 47,720 overlapping windows have finite pointing data, but none lies in either two-dimensional axis-aligned empirical rectangle of earlier-orbit median position or measured centroid. The repeated durations and windows are **not independent observations**, and this is sample-support evidence rather than a p-value. Most *within-window variation ranges* still overlap: the difference is primarily absolute position regime, not every local pointing fluctuation being unprecedented. Therefore matching a later orbit to the earlier orbit's absolute-position-conditioned noise law would extrapolate outside the observed training support. Repeating more bootstrap draws from the same first orbit cannot fix that support problem.

The S11 4-hour positive extreme (BTJD 1616.2801–1616.4454) is 280 accepted cadences from the segment start and 448 from the end. Local flux relative to adjacent equal-duration flanks is +511.81 ppm in SAP and +634.33 ppm in PDCSAP, not a feature present only after PDC processing. Its median POS_CORR1 is −0.029596 pixel (training 4h medians −0.000361 to +0.012977), POS_CORR2 +0.016372 (training −0.012811 to −0.001925). Both measured centroid medians likewise lie outside the training ranges. Local position mean shifts relative to adjacent flanks are much smaller (−0.000092 and −0.000423 pixel); background change −7.1745 e−/s is measured, not established causal. This is a different observing regime, not proof the excursion is instrumental rather than stellar.

For comparison, S10's 4-hour positive extreme is +354.74 ppm in PDCSAP but −0.81 ppm in SAP relative to local flanks; this shows pipeline dependence but is not by itself proof of a false signal. Several negative extrema have limited or absent adjacent-flank coverage at a gap; retain all unavailable values.

Practical consequence: require actual overlap or independently demonstrated invariance of the relevant measurement conditions before transferring an empirical null generator. A model trained exclusively on the existing earlier orbit cannot be certified for the later orbit by increasing Monte Carlo draws. Do not extrapolate or tune absolute-position conditional models on these two already-examined sectors. No new threshold, no new astronomical target, no attribution of a planet or flare, no protected access and no FAP/FPP/NFPP.

The exact full result SHA is c023cde7dbfec103b2ad85692f60eb6fb3d46a8c82fe49581d3c273f5dcb41cf; support result f311c6737b0b35be1e02b02c8dee737f26dc617b8ef30f11e1c5b587df4d3e56. COMPACT files are lossless canonical JSON serialization of the results, independent scripts reconstruct the full hashes using previously preserved original FITS. No duplicated FITS archive.
