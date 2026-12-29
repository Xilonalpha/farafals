# A prospective positive-control frame: exact geometry capacity

This is a public-metadata-only feasibility result for an **independent
sensitivity comparison**, not an independent null set or a selected
validation cohort. No protected roster or observation is examined.
The public, previously authenticated ExoFOP TOI snapshot, NASA confirmed
planet host/transit flag snapshot, 100 native 120-second index resource
shards (1,644,081 rows), and 108 previously verified planned target
lists are reused. Events with published CP/KP status and positive
period, duration and depth are identified; the NASA confirmed-transiting
TIC host corroboration is deliberately host-level, not a proof of
event-level identity or time scale. Epochs do not drive detection or masking.

Of 1,438 CP/KP declarations, 1,420 have positive usable geometry;
1,367 declarations on 1,227 hosts also have exact NASA confirmed-transiting
host corroboration. 1,096 of these hosts have at least two indexed
native sectors, and 909 occur in both chronological halves S1-54 and
S55-100. No FITS coverage, source identity, independence or orbital label
is certified by nominal index metadata.

## Exact packing, with independent upper-bound proof

Each possible (TIC host, early sector/camera/CCD, late sector/camera/CCD)
triple is an eligible **geometric** assignment. Binary optimization
requires at most one assignment per host and per detector-time vertex.
The feasible integer witnesses were verified for all constraints.
A separate linear-programming upper-bound calculation produces
nonnegative rational resource weights w, such that every candidate
triple has sum of its three resource weights >= 1. Thus any feasible
packing has cardinality <= floor(sum w). All rational inequalities
were checked exactly with integer arithmetic; feasible lower bounds
equal these independently certified upper bounds.

| Scope | candidate triples | exact maximum distinct-host detector-disjoint assignments |
|---|---:|---:|
| All host-corroborated CP/KP | 39,953 | 511 |
| 120–<300 ppm, period >=0.6 d | 3,317 | 33 |
| 300–<800 ppm, period >=0.6 d | 12,159 | 139 |

The exact dual numerators at denominator 1,000,000 are respectively
511000011, 33000000, 139000000. For weak nominal depths 80–<120 ppm,
only five corroborated hosts with period >=0.6 d are present in both
halves; a five-host geometric witness matches the cardinality upper
bound. There are zero such complete CP/KP declarations below 80 ppm
in THIS archived frame, not zero such planets in the sky. Depth bins
are disjoint at the event level, but shared hosts make capacities
nonadditive. The previous independently motivated 414-host indicative
paired sensitivity sample size for 5 percentage point gain is thus
geometrically plausible only for the overall positive sample, before
any development/protected exclusions or physical qualification.
For the weak stratum it is demonstrably insufficient. No claim is made
that all 511 will be eligible, that their data are independent, or that
the original 10,000 independent-null requirement is satisfied.

## A separate public benchmark audit

The public independent repository
https://github.com/branefungus/transit-recovery-benchmark-public/tree/40aa0b75bf23f14bed13b66c8f3fcba7be1b9ace
(MIT) provides an interesting detrending comparison, but cannot provide
the required independent positive/negative Hunter validation as-is.
At that exact commit config.py blob f93eed76fb669a523f894a5df6e58b426b99baed
and selection script 00_build_tic_list.py blob
991dd3c9cc9778eca2231ad8630a1f70e99f5d21 select the 30 brightest CP/KP
known-planet hosts. The downloaded data script 01_download_lightcurves.py
blob 57f48f4ef538e283af3d7ab205217fdb4c66e09b chooses one product, stores
time and flux only, and uses author/exposure preferences rather than
mandatory rejection. The injected depth range is 800–3000 ppm;
duration is fixed 2 h and provided to the search. Generation script
02_generate_trials.py blob bce9d7955e38bb0acc7f9a6f16a2e6abce4b385c
calls the injection-free branch on the original known-host light curve,
without removing existing physical transits. Thus these are
injection-free stress trials, not certified astronomical nulls.
09_null_analysis.py blob 047838e0b725a2974706cf43387eae68e1637017
omits nonfinite scores and uses an in-sample threshold sweep.
The committed tic_list.csv, toi_sample.csv, mast_links.csv and
download_manifest.csv are unavailable via exact-commit contents read
(404); the provenance script regenerates links with a live search.
No roster or FITS was fetched, no source results transferred to Hunter,
and no claim of invalidity beyond the specific scientific mismatch.

## Next gate

A prospective positive sample can be designed from this capacity,
using only event-level independently corroborated truth, exact
original FITS coverage, identity and contamination qualification,
predefined strata, and outcome-blind exclusions. Protected cohorts
remain sealed; no blind membership comparison in this step.
The very weak-signal problem requires explicitly labelled
injection/recovery on independently qualified real photometry
rather than declaring the small nominal-positive stratum representative.
The independent null law, 97.5% acceptance standard, FAP/FPP/NFPP,
and whole-family matched-FAR superiority remain unresolved.

Sources: NASA PS/PSCompPars definitions
https://exoplanetarchive.ipac.caltech.edu/docs/API_PS_columns.html
and composite-reference limitations
https://exoplanetarchive.ipac.caltech.edu/docs/pscp_about.html;
TOI definitions https://exoplanetarchive.ipac.caltech.edu/docs/API_TOI_columns.html.
All calculations reproduce from previously pinned public sources
specified in PLAN.json and audit.py. No private identities, new data
download, production modification, probability or APK.
