# Do the independently fitted B-blind signals agree in phase with the six partial fixed-A repeats?

This predeclared follow-up uses the same archived reference-only inputs and all 38 original A qualifiers, with six previously identified clean B_PARTIAL first failures. No new FITS, orbital fit, threshold, or source identity disclosure. Exact `Fraction` arithmetic on the stored decimal ephemerides computes boxes clipped to the original B timestamp hull. A separate exact interval sweep verifies intersection length. This is nominal geometric overlap, **not** cadence-level observed coverage or independent planet validation. In particular, a B-only fit cannot be used to retime A and then called independent evidence.

| Scoped subset | Significant B-blind fit | Zero overlap in B hull | A windows overlapping any B window | Highest fraction of A box time overlapping B |
|---|---:|---:|---:|---:|
| All 38 A qualifiers | 26 | 13 | 333/951 | 84.44% |
| 16 B-only qualifying fits | 16 | 9 | 211/579 | 84.44% |
| Six clean B_PARTIAL first failures | 6 | 4 | 10/184 | **9.26%** |
| Five B-only qualifiers among those six | 5 | 4 | 6/168 | 9.26% |

Among the six partial cases, no A ephemeris has all its nominal B-hull windows overlapping the B-only fit; the median overlap is zero and maximum Jaccard overlap is 0.05593. This is separate from the 24/169 observed supported/covered counts in the preceding analysis. Thus even the five B blind qualifications are not evidence of recovering the same A-clock signal. This narrows the next investigation to A-only clock uncertainty, aliases and/ or different noise or astrophysical signals, rather than bypassing the repeat gate. Geometry does not prove which cause applies or whether any of these are planets. The historical data cannot supply reliable uncertainty bounds or actual overlapping cadence support for that purpose. Do not select the six outcome-aware cases as independent validation.

## Independent external TPS historical context

The existing exact reference-only TPS custody join was separately predeclared and executed. Of the 38 A qualifiers, 29 have historical both-selected-sector no-TCE release evidence and 14 have effective-exact pair no-TCE evidence. Of those six partial cases, five and three respectively. For both subsets, there are no recorded TCE release entries in this retained audit, zero nominal-exact-pair no-TCE evidence, and all exact current product SHA, processing/mask correspondence and TPS sensitivity statuses remain UNVERIFIED. Blank fields are not a negative result. No certified null is established. This is not a new provider query or the reuse of Kepler/TESS calibration probabilities.

Both result JSONs reproduce byte-identically on a separate invocation, and bind the prior parser SHA. `EPHEMERIS_PLAN.json`, `ephemeris_windows.py`, `EPHEMERIS_RESULT.json`, `TPS_JOIN_PLAN.json`, `tps_join.py`, `TPS_JOIN_RESULT.json` document the specific research questions and output. No change to source motor, production, original protocol, protected populations, FAP/FPP/NFPP, or alert rules.
