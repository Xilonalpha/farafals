# Independent Hunter holdout diagnostics

**Scope.** Exact production-numerical source extraction, host JVM. Six target
identities distinct from all 20 TICs in the comparison. The first five and
their archival hashes are selected from existing pinned manifests; these
stars have appeared in earlier engineering pilots, so this is not a new
population or calibration. TOI-519 b was identified by literature and fixed
by sector and product before reading the FITS (deep-plan.tsv). All twelve
original SPOC 120 s files were SHA-verified; initial mismatches from reading
incomplete transfers were not scored. No scoring-period input to A and no
fit/tuning of B. B contributes planning span and one fixed prediction only.
Current/corrected executable jars are the parent's exact paired replay
builds. Errors: 0/30 per arm. Same native cadence counts. No production or
GitHub edits in this audit.

| TIC / target | Mode | Old B → grouped-trend B | Interpretation |
|---|---|---|---|
| 410153553 / LHS 3844 b | Short review | 45/46→45/46, 0 controls | Known period ~0.463 d; not full repetition |
| 34068865 / GJ 367 b | Ultra review | 6/69 (one control)→7/69 (two) | Known period found; both fail A event minimum and B |
| 372207328 / TOI-6324 b | Ultra review | 2/64→2/64, 0 controls | Period matches but fit remains censored; no promotion |
| 309658221 / pulsating EB | Standard | 7/7→7/7, 0 controls | Half orbital period, SDE ≈5.03 after correction and both morphology vetoes fail |
| 53847727 / grazing EB | Standard | 14/14→14/14, 0 controls | Half orbital period, SDE ≈7.63; A morphology rejects |
| 218795833 / TOI-519 b | Standard | 0/18→0/18, 0 controls | 1.26539918 d, 107,524→107,860 ppm, SDE 11.11→11.05. A false→true; morphology passes; B fails |

TOI-519 b is an independently named deep known positive. NASA Exoplanet
Archive gives 1.26523248 d (Hartman et al. 2023) and ExoFOP depth 11.02%;
the replay box depth is a separate TESS-derived measurement. The A period
differs by +14.403 s. Over 592 predicted cycles between A epoch and mid-B
(749.54 days) this gives +142.11 min timing drift relative to the published
period alone, compared to a 49.83-minute full trial width. The nominal nearest
catalog event offset is +139.75 min, combining published timing and measured
trial epoch. These geometric comparisons have no confidence interpretation.
The upper gate change addresses the barrier in A but does not remediate
ephemeris uncertainty; both binary controls still fail full numerical gates.
Net accepted signals: 0→0 in this finite cohort, not a population rate.

## Weak and fixed-window failure classes

- Five of five weak published planets had no matched dominant standard
  peak. Four are inside the planned period window and fail at the ranking
  stage, before the 100-ppm gate; Kepler-1121 b is outside the actual
  maximum (13.15141 vs 13.11477 d). Catalogued depths may be Kepler-band and
  are not TESS depth measurements. The separate 75-ppm pilot preserved
  the injected matched amplitude at the known timing while all A winners
  were the same as in zero injection (three pairs); no blind recovery.
- K2-141 b nominal period drift +31.54 min over 773.22 d exceeds its
  fitted half-width 19.71 min; in contrast, TOI-431 b's −2.19 min drift
  is small against 63.40-min full width, so timing drift alone is not a
  satisfactory causal explanation for its B failure. TOI-500 b has
  −5.82 min period-only drift vs 46.25 min width and only one A event.
- The current B screen measures a height/duration box around a fixed
  ephemeris. Coverage needs two cadences in the box. Support separately
  needs two cadence deficits each at least max(2×flux error, .25×fit
  depth) and event deficit ≥3 times pooled error with lag-one noise
  inflation. The production repeat gate requires all covered events and
  all three phase controls covered, zero control hits. This is explicitly
  a review screen, not optimal pooled matched filtering or a probability.
  OOT clipped lag-one autocorrelation does not measure long A→B epoch
  prediction uncertainty, and same-photometry phase shifts are dependent.
- L 98-59 d S10 demonstrates overlap loss directly: masked observations
  reduce covered windows 4→3 and in-window cadences 19→15. Corrected
  detrending is not a remedy for this loss. No model or threshold change
  in this audit.

Sources: [TOI-519 NASA Exoplanet Archive](https://exoplanetarchive.ipac.caltech.edu/overview/TOI-519),
[TOI-519 sector/cadence Hartman et al.](https://research-repository.st-andrews.ac.uk/bitstream/handle/10023/33315/Hartman_2023_AJ_TOI-4201b-5344b-transiting-giant-planets_CC.pdf),
[correlated transit noise, Pont, Zucker & Queloz](https://doi.org/10.1111/j.1365-2966.2006.11012.x),
[TOI-6255 primary solution](https://arxiv.org/html/2407.21167v1),
[309658221 binary](https://doi.org/10.3847/1538-3881/ab1a3b),
[53847727 binary](https://doi.org/10.3390/physics8040081).
Local established controls: TOI6255_BLIND_DIAGNOSTIC.md,
WEAK_PAIRED_INJECTION_PILOT.md, RESIDUAL_SENSITIVITY.md,
KOTLIN_COHERENT_CONTROL_PANEL.md. No FAP, Android runtime, or complete worker
vetting was tested.
