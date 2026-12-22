# Cumulative Hunter: implementation, completed studies and integration decision

The source inventory was frozen at 19c053834f363ba76e9f25e46f530fc3adff3dc4.
See engine-inventory/ for the exact 597 verified source blobs, 91 engine/native
files, 377 production files, 220 test files and 58 other science-call
candidates. Lexical indexing is not semantic or runtime proof; the worker
call graph and engine families are separately documented. This cumulative
lot corrects evidence persistence and export and adds fixed-A phase/Rubble
review evidence; no new detection or promotion gate.

## Measured comparisons, not claims of discovery

- **Same TESS FITS:** hybrid-comparison/ recomputes 105 archived per-arm rows.
  On the exact 9 planet/6 EB panel, retrospective union of six available
  search methods remains 5/9 correct dominant periods, 3/9 repeats,
  2/9 complete planet numerical passes and 2/6 EB numerical passes.
  Adding the available TLS/SHO subsets does not improve that union.
  These are not independent detector probabilities, not an implemented
  voting ensemble, and not a calibrated false-alarm rate. No detector wins
  a properly controlled equal-FAP comparison on the current evidence.
- **Weak planet additional original mission:** kepler-weak/ analyses 24
  genuine Kepler DR25 FITS for six selected historical hosts/seven weak
  planets, plus 4 real FITS of an external known eclipsing binary.
  The same production Kotlin search slice is used with explicit Kepler
  input translation and appropriate native timing, not a production
  Android Kepler acquisition path. 73,122 blind A trial periods; 1,097
  fixed A-ranked fits tested in separate B. Six of seven known signals
  match period and phase in A (three dominant and three alternatives).
  On B, all six have positive empirical-white pooled fixed-A contrasts;
  five exceed the three positive phase controls; strict repeated-event
  gate accepts zero. The original TESS 0/7 dominant and Kepler 6/7
  dominant+alternate endpoints are separately labeled; these are different
  missions and not an identical-file or equal-false-alarm comparison.
  KIC8111622 has quiet off-phase controls yet a much stronger pooled
  contrast (known EB); it would defeat a permissive pooled-only gate.
  Preserve these observations without treating them as new planetary
  discoveries or authorizing gate relaxation.
- **FPP/NFPP:** fpp-stability/ executes all 16 planned original TRICERATOPS
  references on four disjoint prior FPP-pilot targets (not an independent
  population-level calibration). All 240 scenario integrals captured;
  stable log arithmetic agrees independently with 80-digit verification.
  10× samples do not stabilize HAT-P-18 b, and binary likelihood integrals
  are dominated by isolated draws. Retain all conditional diagnostics but
  do not enable FPP or NFPP. The distinction from blind-search FAP is
  explicit. Prior 360-target orbit-swap study remains complete and does not
  provide adjudicated independent true nulls or complete-family calibration.

## Science architecture from published methods

COUNTESS I, Hotnisky et al. (2026), DOI
https://doi.org/10.3847/1538-4365/ae96ad, integrates heterogeneous TESS
preprocessing, GERBLS, physical fitting, LEO-Vetter and TRICERATOPS.
SHERLOCK (https://doi.org/10.1093/mnras/stae1740) is an integrated search and
validation pipeline. TLS (https://arxiv.org/abs/1901.02015) uses physical
transit templates; its synthetic white-noise operating point cannot be
transferred to this correlated TESS/Kepler search. LEO-Vetter
(https://arxiv.org/abs/2509.10619) calibrates its own injection and
scrambled-control procedure. The original ARIMA/Transit Comb Filter study
(https://doi.org/10.3847/2041-8213/ad0844) compares different complete
preprocessing/search pipelines, not a standalone extra vote.

The current reusable production stages are already in one Hunter worker:
official photometry and selection, Kotlin BLS and persistent grids,
Astropy JNI A-only alternatives, fixed-A B validation, conditional
state-space and physical checks, SWEET/secondary/spatial audit,
event-specific catalogue association, and durable reviews. Do not fork
these into duplicate modules. A second detector's additional proposals
must be scored at fixed A timing on independent B, and the complete union
including selection/masking/algorithm trials needs its own calibration.
A successful catalogue comparison or a descriptive phase statistic does
not constitute a posterior or FAP. The original TLS, GERBLS, TCF and
SHERLOCK reference investigation continues separately; no unfinished
reference result or new Android calibration is claimed here.

No signing or publishing. The new APK and dedicated real interruption
workflow require exact-commit CI. No scientific acceptance claim.
