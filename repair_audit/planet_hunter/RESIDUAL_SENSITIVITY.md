# Hunter residual validation: ephemerides, overlap and termination

## Freeze the catalogue ephemeris and test a different sector

This is a targeted sensitivity check, not a blind discovery experiment. The
archive models below do not use the test sector. The unchanged period/depth
validator is run on real PDCSAP FITS before making any claim; the routine
also measures how many predicted windows retain at least two samples after
masking the *other* known planets. No new FAP is estimated.

- TOI-270 (TIC 259377017): Exo.MAST [S97 TCE 1](https://exo.mast.stsci.edu/api/v0.1/dvdata/tess/259377017/info/?tce=1&sector=s0097-s0097),
  [TCE 2](https://exo.mast.stsci.edu/api/v0.1/dvdata/tess/259377017/info/?tce=2&sector=s0097-s0097)
  and [TCE 3](https://exo.mast.stsci.edu/api/v0.1/dvdata/tess/259377017/info/?tce=3&sector=s0097-s0097).
  Published system: [Günther et al.](https://doi.org/10.1038/s41550-019-0845-5).
- L 98-59 (TIC 307210830): Exo.MAST [S9 TCE 1](https://exo.mast.stsci.edu/api/v0.1/dvdata/tess/307210830/info/?tce=1&sector=s0009-s0009),
  [S9 TCE 2](https://exo.mast.stsci.edu/api/v0.1/dvdata/tess/307210830/info/?tce=2&sector=s0009-s0009)
  and [S1–9 TCE 3](https://exo.mast.stsci.edu/api/v0.1/dvdata/tess/307210830/info/?tce=3&sector=s0001-s0009).
  Published system: [Kostov et al.](https://doi.org/10.3847/1538-3881/ab2459).

| System, test sector | Planet | Fixed period (d) | Observable windows before → after | In-window cadences before → after | Supported after / covered |
|---|---|---:|---:|---:|---:|
| TOI-270, S98 | c | 5.660619 | 7 → 7 | 35 → 35 | 7/7 |
| TOI-270, S98 | d | 11.379248 | 3 → 3 | 16 → 16 | 3/3 |
| TOI-270, S98 | b | 3.359877 | 12 → 12 | 55 → 55 | 10/12 |
| L 98-59, S10 | c | 3.690891 | 6 → 6 | 42 → 42 | 6/6 |
| L 98-59, S10 | b | 2.253598 | 9 → 9 | 47 → 44 | 2/9 |
| L 98-59, S10 | d | 7.450842 | 4 → 3 | 19 → 15 | 3/3 |

No off-phase control hit in those six targeted cases. TOI-270 d is supported at
the published period, but cannot clear four held-out events, and its 11.379 d
period is outside the current *blind* 0.6–8 d grid. The blind 5.688806 d peak is
close to its half-period (5.689624 d), not a new planet, and the original frozen
holdout covered six cycles and supported only four. Fitting the alias did not
validate the physical event independently. The mask now follows the *catalogued
physical period* when an alias matches, not its shorter apparent period.

The L 98-59 b residual has an A-only estimated period of 2.252895 d
(about 61 seconds per orbit below the archived value), SDE 6.4413 against a
residual threshold of 7, and frozen local-phase support 4/9. Replacing the
ephemeris diagnostically with the official one gives 2/9 with the official
duration and depth. Its limited recovery therefore does not disappear with
a fixed archived phase, and the measured overlap alone cannot explain it.
By contrast, masking *did* remove one observable L 98-59 d event in S10 in
this known-ephemeris audit. Report coverage loss, do not impute observations.

## Stop and migrate

No fixed three-pass limit. Stop on no distinct eligible signal, failed
verification for an unmatched signal, an alias of a masked signal, insufficient
photometry/progress (at least 65% retained and at least two additional points
removed in each sector), or the funded amount of BLS grid work. The mobile
deterministic budget is 120 million cadence-fold and phase-width grid units
per target; it charges the actual grid size and remaining A cadence count.
A budget stop is not a negative scientific result. Holdout coverage, off-phase
controls, fixed temporal split and odd/even/secondary gates are unchanged.

Old single-signal cursors/records stay intact. The residual-scan namespace
starts at zero once, checkpoints each processed target, and resumes only
from its own matching input digest. When the original and present inputs are
byte-identical, the UI and receipt show how much of the old eligible roster
has been revisited. A total counter alone cannot prove membership of a
particular roster. JVM and Android test the 2,955 boundary as cursor state
and do not pretend its ordinal keys are real targets. A full scientific
rescan of the user's old 2,955 actual targets is not evidenced by this test.

## Reproduce

Run `python3 repair_audit/planet_hunter/replay-residuals.py /tmp/hunter-fits`.
The same regression/checks run in the dedicated Android CI test on hash-pinned
FITS assets. The two-signal injection is a deliberately labeled test control
only; no simulated observations are written to the application.

## Positive real-FITS checks, full history, and release gate

The targeted positive regression is now distinct from the exploratory residual
and synthetic injection checks. Ephemerides are frozen from an Exo.MAST sector
that excludes the test sector; subtracting/masking other catalogue trains and
retuning the target on the test data are not interchangeable. The regression
masks only the other trains and performs the same repeat, fixed-half, off-phase
and odd/even/secondary gates at the frozen target ephemeris.

| Known planet | Ephemeris fit | Independent FITS sector | Transits supported | Fixed halves | Off-phase hits |
|---|---|---|---:|---|---:|
| TOI-270 c | S98 only | S97 | 7/7 | 4 + 3 | 0 |
| TOI-270 d | S98 only | S97 | 4/4 | 2 + 2 | 0 |
| L 98-59 c | S8 only | S2 | 6/6 | 3 + 3 | 0 |
| L 98-59 d | S8 only | S2 | 4/4 | 2 + 2 | 0 |

These are positive recoveries at externally supplied periods, not blind
discoveries or changes to the period grid. Source ephemerides: [TOI-270 S98
TCE 1](https://exo.mast.stsci.edu/api/v0.1/dvdata/tess/259377017/info/?tce=1&sector=s0098-s0098),
[TCE 2](https://exo.mast.stsci.edu/api/v0.1/dvdata/tess/259377017/info/?tce=2&sector=s0098-s0098),
[TCE 3](https://exo.mast.stsci.edu/api/v0.1/dvdata/tess/259377017/info/?tce=3&sector=s0098-s0098);
[L 98-59 S8 TCE 1](https://exo.mast.stsci.edu/api/v0.1/dvdata/tess/307210830/info/?tce=1&sector=s0008-s0008),
[TCE 2](https://exo.mast.stsci.edu/api/v0.1/dvdata/tess/307210830/info/?tce=2&sector=s0008-s0008),
[TCE 3](https://exo.mast.stsci.edu/api/v0.1/dvdata/tess/307210830/info/?tce=3&sector=s0008-s0008).
The regression logs support and control counts under three predeclared epoch
perturbations (±half a transit duration and unshifted), without changing
production thresholds. A quarter-period off-phase challenge must not pass.

CSV and JSON export every retained signal across TICs, including earlier results
outside the per-target recent cache from this version onwards. CSV includes a
column with the complete source receipt as JSON, e.g. masks, FITS hashes,
controls and catalogue refs. Mirrored entries do not duplicate export rows.
History discarded by versions before the append-only archive cannot be
reconstructed as an old observation; future scans produce new dated receipts.

The dedicated CI now checks Android API 30, 31, 32, 33, 34, 35 and 36 in distinct
jobs, and stages FITS only for instrumentation. It also builds and validates an
unsigned release AAB with the expected package/SDK/FGS declarations, and checks
16 KB native alignment when the bundle contains native code. These are preflight
jobs, not a Play release.

Publication still requires an authorized upload key and versionCode check
against Play Console, a dataSync declaration and video showing actual Start,
ongoing notification and STOP, the Play privacy/Data safety review, and
physical device checks for camera/AR, memory, and production Billing or Pro
entitlement if available. The [Play foreground-service guidance](https://support.google.com/googleplay/android-developer/answer/13392821)
and [16 KB guidance](https://developer.android.com/guide/practices/page-sizes)
describe platform requirements; code alone does not establish Play approval.
