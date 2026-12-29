# Hunter expanded eligibility: real benchmark, synthetic controls, no new alert gate

Run with Kotlin 2.2.21 and JDK 21 from repository root:

    python3 repair_audit/planet_hunter/replay-expanded-eligibility.py /tmp/hunter-depth --kotlinc /path/to/kotlinc

## Real out-of-band depth

TOI-4860 b (TIC 335590096), a known planet with period approximately 1.52 days
([discovery paper](https://doi.org/10.1051/0004-6361/202346999)), was selected
because the NASA Exoplanet Archive PSCompPars tabulates depth >3%. This
selection makes recovery a positive control, not a population test.

We queried the [MAST CAOM service](https://mast.stsci.edu/api/v0/) by exact TIC
and TESS collection. Two official SPOC two-minute light curves from the
later adjacent sectors 90 and 91 are pinned by filename and SHA-256 in the
replay script. This does not mix in the discovery paper's FFI observations
or numerical transit fit. BLS uses discovery-sector flux only; the fixed
ephemeris, fitted depth and duration are tested on sector 91, without
rephasing. The compiled calculation body is extracted from the production
engine, not a new astronomical model.

Observed result: 3,002 discovery and 3,292 held-out processed cadences, 3,123
BLS points, period 1.52276758 d, fitted depth 46,565.33 ppm, SDE 10.7461.
A had 18 supported transit epochs; fixed B gave 9/9 with no standard
phase-control hits. A separate +1/8-period phase control gave 0/10.
Both observed sets passed the existing odd/even and secondary veto.
The existing 30,000-ppm gate withholds this known real signal, even though
these unchanged tests pass. No general sensitivity or specificity follows
from a single confirmed planet.

## Shallow injection controls

After masking the real deep planet's windows, a separately labeled 75-ppm
trapezoid is integrated over a physical 120-second sample with 16 midpoint
subsamples and multiplied into the surviving detrended real A/B flux.
Cadence times, error bars and missing samples are unchanged. This measures
one controlled example after detrending, not an end-to-end injection through
raw photometry, not a limb-darkened physical retrieval, and not a new
observation. Compare untouched noise, a predeclared off-event phase, and
the blind BLS maximum in both discovery streams. Do not treat repetitions
on the same photometry as independent controls.

Observed: 2,830/3,002 discovery and 3,112/3,292 held-out cadences
survived the real mask (both >65%). The injected fixed prediction found
0/17, untouched baseline 0/17, off-event 0/18, all NOT_RECOVERED.
Neither blind discovery stream supplied a significant period. This
does not test below-65% retention, a different star, or detectability
with a different instrument. Do not extrapolate it to all sub-100 ppm signals.

The separate controlled block-removal test keeps the first and last 30% of
the **unmodified** held-out observed flux without adding any signal: 1,974
of 3,292 cadences remain (59.96%). The production residual admission gate
declines this fraction. With the original A ephemeris fixed, the known event
recovers 5/5 covered epochs and the predeclared off-event control gives 0/6.
The synthetic observing mask tests a gap, not what would happen after
modeling and masking a different overlapping planet, and does not calibrate
an alert threshold.

## Scope of current release

Retain the production depth, short-period, EB and residual-retention gates.
The positive >30,000-ppm case identifies genuine incompleteness but cannot
calibrate an alert route. Sub-0.6-day diagnostics already in this repository
document held-out failures even for known planets. The separate EB roster
includes confirmed circumbinary hosts with aperiodic transits; merely
removing that filter without a validated circumbinary template is not
coverage. Masking below 65% changed sampling may produce nonrandom missing
transits; properly compare frozen masks and joint multi-signal fits against
held-out real observations and deliberately overlapping injections before
authorizing a new stage. No FAP, new candidate, or automatic alert is produced.
