# Prior fixed-B control hits often coincide with other catalogued transits

This analysis adjudicates the **origin of existing control hits**, not a
new search or an independent null population. The fixed plan includes
all 95 actual sealed native/alternate and standard-direct routes from
the two prior public regression stars for which original sector-specific
SPOC event clocks are conserved. It covers the four original phases
0, .25, .5, .75 (380 route-phase instances). All original B gate
covered/supported counts, and each archived phase-control count when
present, matched exactly. Only the previously held original two B FITS
were read; no new observation or threshold.

The original per-window gate was augmented only to retain individual
covered windows, hit decision and sums. A separate exact A-only
cross-check was specified after the initial B-event overlap comparison:
apply the independently observed original S97 SPOC ephemerides to
**every one** of those prior B windows, with no B timing fitting.
For both nominal masks, compare center timestamps of the actual
retained photometric observations. The illustrative A error box
uses sigma_epoch + |n| sigma_period and a duration half-width
perturbation, rather than assuming zero covariance. This is a
parameter sensitivity box, not a simultaneous calibrated confidence
interval or a source-exclusion test; no period or epoch optimization.

## Results (route-event instances, not independent samples)

| Original phase and gate decision | Event instances | Any A-predicted nominal overlap | ≥ half of rows overlap A nominal | Any official B fit nominal overlap |
|---|---:|---:|---:|---:|
| Primary hit |321|309|254|309|
| Primary not hit |1837|72|11|70|
| Control hit |216|183|157|183|
| Control not hit |6263|191|67|191|

All **183/216** control-hit instances with nominal catalog overlap in
B also overlap the nominal independently observed A-sector catalogue
timing (and retain at least one overlap center under the illustrative
A parameter box). These repeated instances are heavily dependent:
they frequently refer to the same physical transit in several
closely related orbital trials, so 183/216 is **not** an estimate
of the false-alarm probability or an independent proportion with a
binomial confidence interval.

The original TOI-270 standard route is a particularly useful case.
Its primary passes 7/7 event supports, but a single phase-.75 control
hit generates B_CONTROL_ALERT. The control event center is BTJD
4031.51780479. Of its 47 retained rows, 34 overlap the exact official
S98 TCE3 clock and **33 overlap the S97-only TCE3 prediction**
(26–39 within the illustrative one-sigma parameter box).
The nominal independently observed S97 prediction places its center
24.325 minutes later (8.126-minute epoch/period parameter box);
the official S98 fit places it 23.262 minutes later. The other
two official A TCE windows do not overlap this control.
The A and B TCE3 periods are near 3.36 days, distinct from the tested
5.659-day primary signal. The match is evidence consistent with
a separate genuine transiting event appearing in the control window,
not proof of attribution, novelty, or permission to veto controls less
strictly. This is precisely why different orbital signals sharing a
host need explicit joint evaluation.

Of all 216 covered control-hit instances, 33 have no nominal overlap
with the known A or B event clocks. 37 contain at least one flagged
original raw row in the nominal window; 34 occur within 0.5 days of
an observed gap edge in admitted cadence times. There were no
>0.25-day gaps in the finite *raw* TIME sequences in these two
B products, illustrating why flagged rows cannot be ignored when
describing instrument scheduling. Flags and gaps are descriptive,
not identified causes of the remaining hits. Temporal overlap with
known events also does not resolve instrument contributions.

The bound and timestamps were cross-checked by actual independent
Kotlin/JVM 2.0.21 target17 computation: **8,637/8,637 covered event
windows and 97,704 exact overlap counts** (A-only timing and all
per-TCE uncertainty-box variants). Original gate counts were
verified separately in the Python replay. Both Python output files
and Kotlin transcript were reproduced byte-identically.

This result motivates testing a fixed **joint** model that includes
the separately known A-derived transit alongside the primary and
control phases, not deleting or ignoring the control hit. Because
this diagnosis was obtained retrospectively, even a successful
joint fit here must be validated on a separately frozen population
at equal FAR before any policy change. No FAP/FPP/NFPP is inferred,
no orbital signal is promoted, and no protected populations, new
provider data or production branches are accessed. All original
gate thresholds remain unchanged.

Sources: original [SPOC DV data products](https://archive.stsci.edu/tess/bulk_downloads/bulk_downloads_ffi-tp-lc-dv.html)
and the exact event-specific XML receipts previously conserved,
[Taaki et al. 2025](https://arxiv.org/abs/2504.18706) sections II.2,
III.1–2 and IV (quasi-false-alarm versus confirmed null, operation
cycles). No published detection statistics are transferred.

Reproduction: gunzip the three .json.gz files to their named .json
files, repeat the frozen plan/replay and cross-check scripts, generate
the Kotlin binary input using the included preparer (its SHA is
ccfb98baac127c43a062e0a7058664647440b065c28974e650418e15229008c6).
Compile the included Kotlin source with Kotlin 2.0.21 target17 and
run it against the generated binary. Raw FITS and binary input are
not duplicated. Full initial result SHA
14e7146f4b6a3522f989850806973fa9e0ac9ea8a17127f4b748f1d48cfb3f74;
A-only cross-check SHA
586b831466d00307d9074f77e8c841d8c3a3a3c92849846b9d404770d6e3d8fd.
