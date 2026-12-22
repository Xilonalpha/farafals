# SINTESYS local false-alarm probability: frozen evidence and release boundary

**Source:** 2a3dc7a6d132ed5172e9e1d45d9687f542f160bd. **Status:** calibration
not established. This is a new bounded engineering diagnostic, not operational
FAP. No shared application code, scientific thresholds, catalogue, main
branch, or release/signing state changed.

## What established methods do and do not support

[Jenkins et al. 2015, Appendix A](https://doi.org/10.1088/0004-6256/150/2/56)
and [Twicken et al. 2018, Kepler DV](https://doi.org/10.1088/1538-3873/aab694)
describe statistical bootstrap of the joint correlation and normalization
statistics from out-of-transit single-event statistics, then combining the
observed number of events to derive an MES null tail. The
[TESS Data Products ICD, Rev F](https://ntrs.nasa.gov/api/citations/20205008729/downloads/EXP-TESS-ARC-ICD-TM-0014-Rev-F_v2.pdf)
defines the archived bootstrap significance for that official event. These are
not a calibration of a different box-search statistic, a competing period
grid, alternate normalization, or a full adaptive mobile Hunter search.
Retain existing event-matched official importer; do not attach imported FAP to
a different local signal. An official bootstrap FAP is also not a probability
that the source is a planet.

[Thompson et al. 2018 DR25](https://doi.org/10.3847/1538-4365/aab4f9)
measured completeness with injections and reliability with simulated false
alarm TCEs based on inversion and scrambling. Reliability of a *selected
catalogue*, under its own population and priors, does not identify a
per-target noise-only alarm probability. [Kunimoto et al. 2025 LEO-Vetter](https://doi.org/10.3847/1538-3881/ae070a) specifically found asymmetric
scattered-light false alarms not captured well by inversion and adopted
reordering TESS orbits/sectors. Its published performance is valuable
methodological guidance but cannot certify SINTESYS numerical gates.
Long-term systematics, target/camera/CCD sharing, quality gaps and red
noise preclude treating cadences, phase shifts, grids, or reused stars as
independent null realizations. A matched OU/celerite-like covariance is
not itself evidence for correct extreme tails under nonstationarity.

## New bounded source-execution experiment

See frozen `PROTOCOL.md`, `roster-freeze.log`, `roster.tsv` and `products.tsv`.
Hash ranking before photometry selected three TICs with disjoint sector-pair
blocks from six official archived SPOC indices, excluding names present in
previous audit files; independent true-null adjudication was not supplied.
Downloaded six actual 120s MAST products; file URLs, bytes and SHA-256 pinned.
The exact production Kotlin numerical source is extracted with existing
`engine_slice` and the production SectorCheck implementation. Native FITS
parser, PDCSAP, QUALITY zero, native detrending, standard/short/ultra windows,
full BLS grid per band and fixed A-to-B prediction ran with Kotlin 2.0.20.
For each target A and B were independently deterministically reordered by
swapping the two longest-gap-defined chunks while preserving contiguous
within-chunk times, flux/error pairs, total observation span and the between-
chunk gap. This is LEO-inspired sensitivity analysis, **not** faithful
physical orbit swapping: largest gaps range 0.217–10.97 days and may be
nonorbital. No claimed preservation of systematic correlations across chunks.
Both original and reversed versions have identical accepted cadence counts.

18/18 grids completed, 47,620 total searched period points; 96,643 unique
accepted original native cadences across six products. The transform cases
reuse those same cadences, not six more independent targets.

| TIC / sector pair | original A,B accepted | original max SDE across 3 bands | reordered max SDE | original/reordered A lag-1 |
|---|---:|---:|---:|---:|
|377781561 / 54,55|17,491 / 17,991|5.3775|4.6025|0.006253 / 0.006253|
|224306020 / 76,77|12,760 / 10,410|5.2213|5.2986|0.793717 / 0.793717|
|167654890 / 89,90|20,257 / 17,734|4.8974|5.4645|0.152226 / 0.159272|

All 18 numerical rows failed A eligibility and hence none met all numerical
conditions for the recorded A/B review. This proves neither true-null status
nor an empirical zero-alarm rate. In all six variant cases the all-band max
was higher than its STANDARD-only SDE; the highest band changed under
reordering in TIC377781561. With near-preserved within-gap lag-1 covariance,
reordering can move score tails upward *or* downward. No basis to choose a
transform post hoc as the conservative operational reference. The tiny
sample cannot establish which surrogate matches real null tails. Full BLS
power/residue maxima and event flags remain in `results.tsv` and `summary.json`.
This diagnostic executed numerical sources, not Android WorkManager, live
catalogue filters, adaptive different sector combinations and residual
iterations, alternate astropy regions, pixel vetting, or final promotion.
Those omissions prohibit interpreting any row as a complete deployed alarm
outcome. No APK work or UI claim is made by this experiment.

## Finite operational acceptance (do not relax existing protocol)

The 1% endpoint must name the event: probability an eligible *noise-only*
deployment target produces any alarm under the entire frozen family of
searches. If the desired endpoint is planet-candidate false discovery,
separate astrophysical impostor and noise mechanisms; EB controls are
real photometric signals. One unit = one independently justified target or
instrument/acquisition cluster. Split reference and validation before opening
scores, freeze releases, time span/coverage, flux channel, quality flags,
resource policy, terminal outcomes, hypotheses (including elevation of any
current shadow-only method), and population/eligibility. Preserve separate
strata when coverage, brightness, noise, detector or cadence differ; do not
pool without predeclared population weights and simultaneous error allocation.

Existing `fap_protocol.md` and `strict_fap_stages.py` require one
**complete predeclared search maximum per target**, no empirical probability
unless external adjudication/comparability holds. The generic historical
FapTrace harness executes a different single-product search. To certify the
current Hunter specifically, capture every reachable executed grid, residual
pass, selected alternative/method, plan and resumed replay under a fixed
deployment policy, with target-level complete endpoint and terminal status.
A failed or unfinished search is unresolved and conservatively counted as an
alarm in fixed validation, not a quiet negative. A maximum over three
first-pass bands is valid only for that named subfamily, not full Hunter.
Only when discovery and validation use the exact same function on eligible
units is reference rank comparability plausible.

For null-exchangeable reference maxima X_i and one fresh maximum X, the
plus-one rank p=(1+#(X_i>=X))/(n+1) is conservative as an upper-tail test,
because all n+1 positions are exchangeable and ties count against rejecting.
This is a population-calibrated p-value under stated assumptions, not an
individual conditional FAP absent justified transport. Use an untouched
validation cohort at a boundary selected on reference data only.
If the validation units are independent Bernoulli outcomes under a common
deployment law, apply exact one-sided binomial Clopper–Pearson bound; count
unresolved as alarms. At 95% confidence U_95<=0.01 is the user's acceptance
target. Retain the stricter existing two-stage 97.5% allocation; it implies
the 95% requirement:

| design | reference | independent validation | max alarm/unresolved count | upper confidence |
|---|---:|---:|---:|---:|
| strict 1% | 10,000 | 12,000 | 98 |97.5%|
| exploratory 0.1% (only separately after 1%) |100,000|120,000|98|97.5%|

These are existing prespecified design arithmetic, not counts acquired today.
One-sided 95% exact zero-alarm minimum =299 independent units; for 1, 2, or
5 alarms/unresolved, minimum 473, 628, 1,049 respectively. 97.5% zero count
minimum 368. Even if the three additional targets somehow became true
independent adjudicated nulls and all alarms were zero, their hypothetical
upper bound would be 63.16% (95%) and rank floor 25%; current valid n=0, so no
upper bound or local FAP is reportable. Exact gate tests executed 3/3
(`marginal-tests.log`); `acceptance-bound.json` generated by the existing
strict assessment with empty eligible splits, explicitly incomplete. Stop
this bounded lot, not optional-stopping on confidence intervals.

A possible alternative worth external review is a truly representative
unlabelled mixture sample *with an independently justified upper bound*
pi_max<1 on its fraction of real detectable transit/eclipsing signals.
For event rate q = (1-pi)p0+pi*p1 and all p1 in [0,1],
p0 <= q/(1-pi_max). Therefore an honest external pi_max and a valid one-sided
upper confidence limit U_q could support a conservative population bound
U_q/(1-pi_max). A pi_max bound may itself have uncertainty, requiring
simultaneous coverage allocation. Neither catalogue absence nor this
engineering roster identifies pi_max. Without an external contamination
bound, choose pi=1: the observed mixture law could be identical for any
p0 in [0,1], so p0 is not identified. This does not claim that external
adjudication will never be feasible. It identifies exactly the missing
evidence. The arithmetic for illustrative known pi_max scenarios is
reported separately, not deployed.

Multiple targets: if marginal p-values are valid, Bonferroni/Holm controls
a prespecified family without independence. The family of repeated user-
triggered searches and adaptive new candidates must be declared or a valid
sequential alpha spending/e-process constructed. These are not empirical
survey false-alarm *probabilities* unless the survey endpoint and dependence
law are measured. No threshold is transferred and no FAP activated.

Reproduce with:
```sh
bash reproduce.sh /path/to/clean/2a3dc7a /tmp/sintesys-fap-orbit-reproduction /path/to/gradle-8.11.1/lib
```
Requires Python/SciPy, JDK, and Kotlin 2.0.20 compiler jars. Official source
revisions fail digest verification rather than silently substitute products.
The source/harness/roster/data identities and outputs are auditable. This
bounded experiment is not an external certification or proof of null-law
transport.
