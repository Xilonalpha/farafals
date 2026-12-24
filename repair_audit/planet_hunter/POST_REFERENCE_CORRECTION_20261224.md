# Post-reference correction scope — 24 December 2026

Baseline: exact 9c72b78796c03969b1a5d88aab0291a67a251c80. The preceding
reference census attempted 10,000 observational targets, with 9,978 complete
standard numerical A/B pass-1 replays. Neither this census nor catalog absence
certifies an independent noise-null population. The preceding 144 trial
experiment comprised 120 controlled synthetic injections into real host
photometry (24 hosts × 5 depths) plus 24 unmodified baseline pairs, not
144 independent injections. The 12,000 validation and separate 290 protected
observations remain unopened. No raw research data or private community
photometry is added to this repository.

## Implementation and scientific boundary

- HunterBlsResolution.HALF_CELL_REVIEW is a nested logarithmic grid and
  double phase resolution. The nearest-grid timing and phase quantization
  error is reduced; the existing 25/256 duty-cycle maximum is preserved as
  50/512. The standard numerical engine and promotion thresholds are unaltered.
  Separate file-backed spectra, checkpoint identity, completed score scope
  and time/resource slices ensure the second grid cannot masquerade as the
  standard score family or a calibrated probability. Interrupted coverage is
  pending, not negative. The higher-resolution fit is an independently
  nominated A-only hypothesis, not a statistically independent observation.
- Coherent discovery review is no longer hidden behind standard A
  qualification. The local-duty-cycle geometry guard is applied to the
  actual local search interval rather than an unrelated global minimum.
  Physically estimable seed hypotheses may be inspected in fixed B with
  immutable A timing; the existing A qualification and all promotion gates
  remain unchanged.
- Joint exposure-integrated GLS fits the fixed primary plus predetermined
  phase controls simultaneously with A-frozen covariance. The independent
  sector measurements, conditional signed contrasts, covariance-aware
  conditional errors, incomplete coverage and conservative cross-sector
  error upper bounds are explicitly retained. This is not a FAP, FPP or
  NFPP, and no fit in B selects period or phase.
- Terminal grid receipts retain uncensored scores and checkpoint identity
  separately by band/score/revision. CSV/export retains audit data. The
  maximum of the whole worker search family remains explicitly unavailable
  until full frozen endpoint and external null adjudication are demonstrated.
- Revision-scoped periodic review cannot reuse the old completed cursor
  as evidence of new review coverage. Historical rows and prior cursors
  are retained; existing monotonic history and deduplication policies apply.

## Validation

Tests exercise exact standard parity, disjoint dense checkpoints,
resume/corruption handling, local duty-cycle geometry, joint covariance
against an independent dense oracle, duplicate/overlap and incomplete
sector guards, and refusal to invent calibration. All existing tests
remain active. The paired exact Kotlin comparison completed all 216/216 trials: 144
previous and 72 newly selected development trials (12 distinct hosts;
no protected observation read). At each depth, the old 24-host matched
blind A period/phase counts (standard → nested half cell) are 0→0 at
50/80/120 ppm, 6→8 at 300, and 17→17 at 800. Complete fixed B repeat
and morphology endpoint 2→3 at 300, 7→8 at 800. On the new 12-host
confirmation development panel, 50/80 remain 0→0; 120 yields 2→2
matched A but no qualification; 300 3→3 A and 1→1 matched B; 800 6→6
matched A and 2→2 matched B plus morphology. Zero-injection original
curves give zero A qualification and repeat for both, not independently
adjudicated nulls. The narrow old-panel benefit does not replicate as
aggregate superiority on the new panel.

A separate real-flux fixed-truth GLS comparison completed the same
216 cases, joint control and prior pairwise fits retaining comparable
signed depth (e.g. at 80ppm, dev 78.67 versus 78.69; confirmation
78.29 versus 78.26). Among 25 pre-existing blind qualifying A fits,
all fixed-B joint reviews completed; 11 cases not strictly repeated
have a primary depth greater than all four controls. That is
conditional evidence, not an accepted decision rule, not a population
sensitivity estimate and not calibrated FAP. No whole-worker
calibration or approval of increased automatic acceptance.

## Method references

- [Astropy BoxLeastSquares](https://docs.astropy.org/en/stable/timeseries/bls.html),
  existing BSD-licensed fast implementation, comparative only.
- [Transit Least Squares](https://arxiv.org/abs/1901.02015), original
  TLS reference, separate method and score family.
- [Kepler data validation original methodology](https://doi.org/10.1088/1538-3873/aab694):
  full search statistic and relevant noise-only distribution required.
- [LEO-Vetter original preprint](https://arxiv.org/abs/2509.10619):
  TESS-specific detector/false alarm and pixel vetting.
- [TRICERATOPS](https://arxiv.org/abs/2002.00691):
  separate astrophysical scenario probability and nearby-source probability,
  not a substitute for noise FAP. No local probability values are enabled.
