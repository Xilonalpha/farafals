# Actual B control flags versus overlapping-catalogue conditional fits

The earlier original event preimage recovery (37dd953) provides actual
Hunter control decisions. The earlier conditional fit study (4ead5cb)
uses the same fixed A-identified geometry, B prepared photometry, and
A-sector SPOC catalogue timing as nuisance templates. Neither uses B
timing optimization. This study joins those previously separate evidence
streams on the exact binary64 period, epoch and duration, TIC, pass, and
pinned prepared B input/actual route mapping. All 98/98 distinct clocks
join; 100 actual B receipts include two duplicate clock aliases. All
300 off-phase receipt slots reduce to 294 distinct geometry/phase keys,
zero contradictory control-hit labels. Four unavailable keys remain
unavailable; all 290 measured keys have all three reference fits before
and after catalogue conditioning. The real original gate is not modified.

The following is a *descriptive* comparison using the existing illustrative
levels 3 and 5, not a significance threshold or test. Conditional reference
z scores are not the original gate's individual-event statistic. Different
models and nearby clocks share photometry and are not independent samples.

| Actual original phase | Fixed reference model | Measured keys | z>=3 before | z>=3 after | Fell below 3 | Rose to >=3 |
|---|---|---:|---:|---:|---:|---:|
| Control hit | White | 115 | 30 | 9 | 25 | 4 |
| Control hit | OU 400 ppm/.02d | 115 | 11 | 5 | 9 | 3 |
| Control hit | OU 1000 ppm/.08d | 115 | 5 | 1 | 4 | 0 |
| No control hit | White | 175 | 4 | 6 | 0 | 2 |
| No control hit | OU 400 ppm/.02d | 175 | 1 | 1 | 0 | 0 |
| No control hit | OU 1000 ppm/.08d | 175 | 0 | 0 | 0 | 0 |

45/115 original-hit geometries have reduced signed z in all three reference
models. 8/115 change from positive to nonpositive in all three; 55/115
remain positive across all three after catalogue conditioning, versus
54/115 before. This demonstrates that independently timed overlapping
catalogue transits explain a portion of the stronger phase contrasts,
not that all such hits are due to transits, nor that remaining hits are
noise. In the white model two originally no-hit geometries newly cross
level 3, illustrating that nuisance modeling can *increase* some scores.
Catalogue timing uncertainty, contamination and actual residual covariance
remain unresolved; cannot infer equal-FAR detection improvement or remove
control gates on this evidence. FAP/FPP/NFPP remain unavailable.

No new photometry, model fit or catalogue query. Inputs pinned in PLAN.json.
Every finite reference fit's z and gain are independently checked against
its original depth and error. The deterministic aggregate rows are checked
by an independent SQLite query (870 rows, six groups); no individual rows
are committed. RESULT SHA 561833ae12223e536872f23b0b66a7441da62f9e1b8921196d85dd04be2eab5a.
