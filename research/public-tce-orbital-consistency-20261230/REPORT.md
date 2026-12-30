# Public SPOC repeated-event ephemeris consistency

This offline study reuses the authenticated nine official TESS SPOC TCE tables and matching CDPP lists. The public frame remains unchanged. Its 14,869 early/late sector pairs include 806 with TCEs listed on both visits. Such a pair is not necessarily a repeated orbital signal.

Before examining event-level outcomes, the plan fixed the existing historical 1% period-comparison tolerance, descriptive harmonic ratios, nominal A-only ephemeris extrapolation, symmetric B-only diagnostic, and a center-overlap comparison with the half-sum of transit durations. There is no refit on B and no change to Hunter's criteria. A second analysis fixes one lexicographic sector pair per host from the seven releases with count-reconciled historical denominators, without access to TCE outcomes during selection. This is a distinct-source diagnostic, not proof of statistical independence.

| Scope and fit | Both listed | Direct period and both nominal phase directions compatible | A-only compatible | B-only compatible | Direct period but neither phase | Harmonic only | Different period | Invalid |
|---|---:|---:|---:|---:|---:|---:|---:|---:|
| All pairs, full fit | 806 | 228 | 109 | 89 | 173 | 35 | 172 | 0 |
| All pairs, trapezoid | 806 | 91 | 105 | 65 | 338 | 35 | 171 | 1 |
| Fixed one pair/host, full fit | 167 | 55 | 22 | 11 | 35 | 7 | 37 | 0 |
| Fixed one pair/host, trapezoid | 167 | 24 | 19 | 10 | 70 | 7 | 37 | 0 |

All candidate combinations are also counted in RESULT.json. Pair categories use a fixed descriptive priority, not a posterior identity or a promotion rule. A pair with any combination satisfying both directions is classified first; A-only precedes B-only, so those two category counts may hide alternative pairings; the combined counts are not a false-alarm estimate. The one-fixed-pair set contains 3,249 distinct TICs, with 104 early-only, 50 late-only, 167 both, 2,928 neither listed.

The full-fit direct-period combinations have a median nominal A-to-B epoch residual of 2.70216 h in the entire frame; the diagonal-only formal propagated epoch difference uncertainty has median 35.73262 h (1,132 estimable combinations). Trapezoid fits have median residual 4.72948 h and no estimable propagated error from the reported fields. The nominal phase-window overlap is therefore deliberately not an uncertainty-aware statistical exclusion. No covariance is supplied by these CSVs, and catalogue fit uncertainties may themselves be inadequate for multi-year extrapolation. A failed nominal phase comparison may reflect poorly determined periods, aliases, different events, or real timing variations; a successful comparison may reflect a repeated astrophysical or instrumental signal. The time-zero offset BJD minus 2457000 is checked at printed precision without automatically asserting a physical time transformation.

Both fits and the fixed selection are reproducible; independent float remainder agrees with Decimal ephemeris propagation, and SQLite reproduces all 3,249 fixed pairs. Source file digests are recorded. The study establishes that classifying both-listed TCE pairs as repeated orbital detections is unjustified, and that TCE fit choice materially changes nominal long-gap compatibility. It does not adjudicate source identity, actual photometric coverage, a statistical null, or FAP/FPP/NFPP. No protected data or new observations were accessed; original cohort unchanged.

Sources: [TESS bulk TCE tables](https://archive.stsci.edu/tess/bulk_downloads/bulk_downloads_tce.html), [TESS data products description](https://archive.stsci.edu/files/live/sites/mast/files/home/missions-and-data/active-missions/tess/_documents/EXP-TESS-ARC-ICD-TM-0014-Rev-F.pdf), [NASA Exoplanet Archive related Kepler TCE field definitions](https://exoplanetarchive.ipac.caltech.edu/docs/API_tce_columns.html). The Kepler field documentation is contextual only; TESS inputs are the actual nine TESS files.
