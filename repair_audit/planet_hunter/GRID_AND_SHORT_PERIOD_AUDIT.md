# Hunter grid and sub-day audit

## Production search

For each residual pass, the largest trial period allowed by the observed
endpoints is min(spanA, spanB)/(N−1), with N=3 for the first pass and N=4
after masking. This is a geometric envelope, not evidence that the gaps
contain transits. The real cadence/holdout and off-phase checks still apply.

For a log-period step h, the worst relative adjacent-period change is
expm1(h). The planner requires spanA × expm1(h) ≤ 0.075 day, and keeps the
historical log-grid density when this already satisfies that envelope.
This is a numerical engineering bound, not a validated detection probability
or assurance of completeness for narrower transit shapes. See
[Ofir (2014)](https://doi.org/10.1051/0004-6361/201220860) for a
duration-dependent frequency-grid approach; the present code is not an
implementation of Ofir's cubic sampling.

The historical 4,096 is no longer a hard limit for Hunter; the planned
number may rise above it. The safety envelope remains 65,536 points plus a
per-target cumulative limit of 120M (single) or 420M (multi) cadence/phase
work units. A whole pass that cannot be reserved is recorded as not executed;
neither the interval nor the precision is silently reduced. The search
checks cancellation every 64 points. These resource limits are not FAP.

## Short-period diagnostic only

The production 0.6-day floor is unchanged. The separate 0.35–0.6 day
diagnostic uses a tighter 0.01-day engineering drift bound, the production
weighted fit, genuine SPOC PDCSAP native 120-second files and a frozen
held-out ephemeris. No catalogue values enter fitting.

* LHS 3844 b (TIC 410153553), S27→S28: fitted 0.4629640235 d, SDE 12.652,
  A 36 supported events, B 34/46 with zero off-phase controls. Both eclipse
  vetoes pass. The independent all-covered-events gate does not pass.
* Independent descriptive replication, S67→S68: fitted 0.4629196074 d,
  SDE 13.118, A 31 events, B 30/44 with zero off-phase controls. Rejected.
* TOI-1807 b (TIC 180695581), S22→S23: fitted 0.5492142828 d, SDE 9.584,
  A 3 events, B 2/31, off-phase control 2. Rejected.

NASA archive references used for post-hoc identity only:
[LHS 3844 b](https://exoplanetarchive.ipac.caltech.edu/overview/LHS%203844%20b)
and [TOI-1807 b](https://exoplanetarchive.ipac.caltech.edu/overview/TOI-1807%20b).
The S27→S28 hashes are pinned by replay-residuals.py; both FITS products
can be replayed in the JVM and Android CI. No local FAP is reported and
no threshold was changed to promote these results.
