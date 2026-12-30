# Rounding-aware epoch compatibility and shared Gaia covariance

The previous nominal propagation showed that a 24.294639 arcsec planned-coordinate difference can plausibly be associated with large proper motion. Its individual best-fit epochs, however, were outside their sector intervals for 72 of 74 visits. A point estimate of epoch from a coordinate printed to four decimal places is misleading, especially at low proper motion. This new study uses the complete rounding cell and correctly shared covariance, not another point-fit or a catalogue-identity promotion.

## Custody and scope

The nine previously verified full public MIT target lists have all been restored byte-for-byte, matching the original hashes in research commit ae10b163 and the actual S109 acquisition in fb5113f. The local name "planned.txt" for S109 was originally CSV content; an initial wrong-format whole TXT GET is retained as a distinct nonmatching response. The first correct public CSV GET matched the prior SHA exactly. No changed source or selected individual roster was submitted. The unchanged 25 contextual weak-precision hosts, 23 exact paired aliases, 23 actual already acquired Gaia DR3 rows and all 82 visits/64 possible early-late pairs were preserved. Eight visits and eight pairs lack the requisite astrometry. The provider had returned the exact requested set with an OVERFLOW marker; this still does not certify external catalog completeness or DR2–DR3 physical association. No new targeted query, protected data or FITS.

## Conditional rounding model

The Gaia rectilinear barycentric model follows the official [Gaia DR3 transformation and error propagation documentation](https://gea.esac.esa.int/archive/documentation/GDR3/Data_processing/chap_cu3ast/sec_cu3ast_intro/ssec_cu3ast_intro_tansforms.html). We model each printed target-list RA and declination as a nearest-rounding cell at its actual decimal precision, explicitly conditional on rounding and the single-source model. For each of 74 covered visits, all RA half-plane and declination cone boundary crossings of the unnormalized linear position vector were enumerated analytically over J1990–2035; direct spherical containment on an independent fixed 0.1-year grid agrees with the resulting interval partitions. Exact DRN start/end spans S31–34/105–107 and official [S108](https://tess.mit.edu/observations/sector-108/) / [S109](https://tess.mit.edu/observations/sector-109/) whole-day spans were used, not unknown per-target exposure windows.

* 74/74 have nonempty nominal rounding-compatible epoch intervals.
* 70/74 intersect their documented sector science span; 68/74 contain the sector midpoint.
* 51/56 covered pairs have both corresponding windows compatible.
* Common-epoch coordinate compatibility counts are J2000 7/74, J2015.5 24/74, J2016 38/74. The median possible epoch interval length is 11.05 years over the explicitly bounded study domain.

Thus rounding alone substantially changes the meaning of the old point epoch estimate. Compatibility cannot establish the true coordinate epoch, identity, or astrometric accuracy.

## Shared-coordinate error propagation

All 23 published five-dimensional astrometric covariance matrices are positive definite; 14 have measured radial velocity and nine use conditional zero radial velocity. Let J_A and J_B denote the Jacobians of the two propagated proper directions in the common reference tangent plane. The conditional covariance of the vector displacement is (J_B−J_A) C (J_B−J_A)^T. Adding independent position covariances J_A C J_A^T + J_B C J_B^T double-counts the shared reference solution. Finite-difference step-halving maximum absolute discrepancy is 1.41e-6 in the Jacobian. Across all 56 pairs, the largest-eigenvalue standard deviation ratio (shared versus incorrect independent calculation) has median 0.488, range 0.471–0.515. These are formal conditional covariance scales, not empirical uncertainty coverage.

For the previously known maximum discrepancy, observed separation 24.294639 arcsec, nominal midpoint displacement 24.019104 arcsec, difference 0.275536 arcsec. Shared formal tangent displacement uncertainty 0.825 mas versus the independent approximation 1.738 mas. The two sector windows are **not jointly compatible with the exact nominal printed-coordinate rounding cells** in this model. The proper motion explains most of the gross displacement, but the omitted actual coordinate-epoch convention, decimal rounding assumption, apparent parallax, source photocentre and pixel response prevent certifying its physical identity or aperture donor. Do not select or exclude this host based on that result alone. No claimed probability.

Exact output is byte-identical across repeats. No scientific controls are admitted, no change to Hunter code, no thresholds, no APK, no FAP/FPP/NFPP. Further useful work requires actual independent source association and aperture/field-neighbour evidence, not repeating epoch point-fits.
