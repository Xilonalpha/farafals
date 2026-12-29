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

## Variable period envelope and blind multi-sector mode

The production adaptive planner uses at most two products per group (2+2),
preserving its live index seeds, nearest eligible archived sectors and the
chronological split. A separately named experimental entry point permits 3+3
on explicit invocation in tests; it is not selected by the app. Do not mix the
two groups or treat the metadata snapshot as proof a FITS file is reachable.

The next paragraphs describe the historical fixed-roster regression, retained
as a benchmark rather than a description of every current production mode.

Hunter now offers two fixed four-sector rosters in addition to the single-sector
pairs. The leading two verified native-cadence PDCSAP products are detrended
separately and combined for discovery; the latter two are held out. Membership
is deterministic from the intersection of exact MAST indices. A conflicting
target, shared product hash, duplicated sector, or overlapping time span is
rejected. All four product IDs, hashes and cadence counts travel with each
signal receipt in CSV/JSON; the first product of each group remains in the
legacy columns for compatibility. A new search-policy cursor restarts earlier
rosters once without deleting their history.

For pass one the design requires at least three distinct observable transit
epochs in discovery and in the held-out group; residual passes require at
least four in each, with at least two supported epochs in each fixed holdout
half and zero controls. Two events alone leave more cycle-count/period aliases.
A third helps resolve the spacing; for residual searches a four-event floor
makes the 2+2 split possible without accepting a one-dip half. Gaps and masking
must still leave real cadences in each counted window. These are engineering
acceptance criteria, not a significance threshold or evidence of Gaussian
noise. TESS SPOC historically accepts two events with its own MES and
consistency checks; that standard is not transferred to our BLS method
([NASA Sector 1 report](https://ntrs.nasa.gov/citations/20190002535),
[Guerrero et al.](https://doi.org/10.3847/1538-4365/abefe1)).

Given a span S and N requested centers within it, the conservative envelope
uses P <= S/(N-1), applied to both groups. This can omit edge-only events and
does not invent continuous coverage through a gap. The former eight-day
ceiling is removed. The tested lower limit remains 0.6 d. Retain the existing
weighted BLS and its 4,096-point cap; when needed shorten the upper end so the
estimated accumulated timing drift per logarithmic step stays within a declared
0.075-day engineering envelope. The finest achievable scale is reported with
each result; narrow signals may still be missed. Budgets charge the grid against
the number of remaining A cadences. Multi-sector mode has a finite 420 million
fold/phase-bin work allowance, vs 120 million in single-pair mode. No B flux is
used for selection or retiming.

In the blind regression, inputs are only FITS samples, date spans, numerical
controls, and partition boundaries. Failure/success is decided on frozen B
predictions. For ordinary 1:1 signals in multi-sector mode the residual mask is
from the local discovery fit. A catalogue is not an input to BLS. If a
physical-period alias mask is needed in production, its published fit must end
before the first validation sector; otherwise the system stops rather than
reusing validation photometry through a catalogue fit. The harness compares
periods with known identities only after the fit and holdout checks.

| Blind real FITS roster | BLS pass | Local period (days) | Search maximum (days) | Discovery epochs | Held-out result |
|---|---:|---:|---:|---:|---|
| L 98-59: A=S9+10, B=S11+12 | 1 | 3.6903898733 | 25.6911 | 13 | 10/10; controls 0; both halves pass |
| L 98-59: same roster, local masked residual | 2 | 7.4508547904 | 17.1274 | 6 | 6/6; controls 0; 3+3, both halves pass |
| TOI-270: A=S3+4, B=S5+30 | 2 (diagnostic) | 11.3811652646 | 16.7758 | 4 | 2/4, one half failed; not accepted |

Both L 98-59 passes also passed odd/even and secondary tests; the second peak
is L 98-59 d, identified after recovery. Cumulative BLS work reached 103,006,208
units after the two passes, below the multi-sector allowance. The TOI-270
challenge establishes that the BLS search actually evaluates beyond eight
days, but not that a blind extrapolation across this roster validates d. It
forces a local-mask diagnostic following the first trial regardless of that
trial's holdout result; a deployment never promotes an unmatched trial from
such a diagnostic. Frozen published-ephemeris tests remain separate.

These checks are a replay of the production discovery/holdout mathematics and
FITS interpretation, not a claim that the full handset worker has rescanned
the survey or that its false-alarm rate has been calibrated. The L 98-59 blind
check runs in both JVM and every Android matrix variant. The longer negative
challenge runs in the JVM replay.

## Durable full-grid execution (v3)

The work allowance is now a slice limit, not a reason to call a partially
searched target negative. The app persists the evaluated prefix, powers and
best-fit state with an input identity and checksum. It recomputes the original
global SDE over the complete grid, never ranking separate chunks as if they were
independent searches. It commits the target cursor only after the terminal
analysis. Relaunch/retry reconstructs the same data and resumes the verified
prefix. If the observations change, old powers cannot be reused. A grid outside
the representable safety limit is reported as blocked, not covered.

The v3 cursor starts independently of the v2 cursor, because v2 could close a
target with an unsearched band. Earlier results are retained. The displayed
legacy replay cohort uses only byte-identical catalogue digests, and this
migration is not evidence that the earlier cohort has already been rescanned.

## Audit: single-product A/B scope

The initial BLS band now uses the actual span of the holdout group for every
roster, not just for multi-product rosters. Before this change, the single-pair
path could stop on a broad A-only global maximum without computing the
A/B-constrained periodogram. Observed B flux never enters the discovery fit.
The explicit additional FITS download trades transport cost for a reproducible
test domain; a failed fetch is not proof of no transit.

The terminal receipt distinguishes evaluated grids from unsearched bands and
keeps the minimum, maximum, number of points, spans and drift. It does not
imply all planets, continuous coverage, or validity of the sub-0.6-day band.
The NASA TESS Sector 1 release documented a 0.2-day SPOC search minimum
(https://ntrs.nasa.gov/citations/20190002535); this does not calibrate our BLS
pipeline. Ofir (2014, https://doi.org/10.1051/0004-6361/201220860) relates grid
spacing to transit duty cycle and cautions that BLS background varies with
frequency. Independent validation remains necessary before promoting a new
band or changing statistics on a longer grid.
