# External control feasibility: ExoVetter/Corazon and Kepler adjudication

Research only, 2026-12-28. No new target identities, protected population access,
photometry, Hunter invocation, production change, threshold change, or FAP.

Dallas et al. (2026), [PASP 138 104504](https://doi.org/10.1088/1538-3873/aeab34),
[arXiv:2610.32949v1](https://arxiv.org/html/2610.32949v1), sections III.1–III.8,
is a substantial independently published *candidate selection* resource. Its
no-KOI sample contains 177,850 distinct targets and 311,381 TGLC light curves
from sectors 14, 15, 16, 26. The authors cross-match Gaia and Kepler identifiers,
excluding ambiguous TIC-to-multiple-DR3 assignments; this does not certify
aperture independence or overlap against our sealed populations. They explicitly
describe imperfect Kepler truth, selection of mostly FGK stars, and in-sample
threshold tuning. The reported searches used TGLC PSF/aperture photometry and
Corazon, not our native SPOC 120-second PDCSAP A/B engine; numerical results are
not transferable. The per-target run output is described as stored in the
authors' S3 bucket; no public full roster/result-table link was established in
the paper or [pipeline repository](https://github.com/spacetelescope/corazon).
No external contact was initiated.

## Exact aggregate feasibility, not individual qualification

Under the interpretation of one light curve per target per sector in Table 1,
the four set cardinalities and their union imply sharp bounds:
- 95,241–133,531 targets with at least two TGLC sectors;
- 95,241–102,457 targets in both S14 and S15.

The lower bound follows from inclusion-exclusion on S14, S15. The upper bound
on multisector count follows by counting excess memberships over the union;
each multisector star contributes at least one excess membership. Explicit
nonnegative integer subset allocations attain each endpoint and are checked by
the companion script (no sampled or inferred individual IDs).

The official historical [TESS DRN23](https://archive.stsci.edu/missions/tess/doc/tess_drn/tess_multisector_14_16_drn23_v02.pdf),
Table 2, instead has 17,423 native two-minute multisector searched targets across
S14–16 (10,150 in two, 7,273 in three); 1,158 had TCEs. Thus 16,265 historical
no-TCE targets in that native multisector search are an *unjoined* pool, not
a count of no-KOI matches, present-day eligible controls, or independent nulls.
S26 and other releases are not covered by this bound.

The paper's Table 3 all-SNR row has consistent arithmetic (72,886–72,727=159).
The remaining counts implied by effectiveness and by the last column differ
for the high-SNR short-period aggregate (2 vs 65), bright (1 vs 10), and dim
(1 vs 55). The public aggregate does not resolve whether distinct denominators
or transcription account for these discrepancies. Do not recast those
numbers as a per-host or Hunter false-alarm probability.

## Shortest prospective application

The [NASA DR25 completeness resources](https://exoplanetarchive.ipac.caltech.edu/docs/Kepler_completeness_reliability.html)
include per-target window and depth sensitivity products and finite detection
efficiency. A Kepler non-detection could strengthen independent adjudication
only for a clearly defined compatible signal domain; it is not proof of no
TESS-detectable transit, nor an instrumental-null distribution. A practical
metadata-only pilot would join public native S14/S15 LC index, TIC Gaia/KIC
links and Kepler stellar completeness metadata; retain incomplete or ambiguous
rows unresolved; report counts before any photometry. Protected overlap must
remain blind and separately authorized. Measure and bound shared detector/time
dependence at the final score level before assigning independent units.
The exact official index URL subsequently worked on one bounded request per
sector. The pilot below therefore evaluates that prerequisite instead of
stopping at literature feasibility. No large FITS download or new workflow.

This path cannot yet replace the frozen 10,000 independent-null protocol.
No probability or user-facing scientific capability was changed. 0 newly
qualified independent terminal nulls; FAP/FPP/NFPP remain unavailable.

## Actual bounded public metadata pilot

Four original MAST native LC indexes (S14/S15/S16/S26, 15,736,991 bytes total
as hashed in NATIVE_METADATA_PLAN.json) were retrieved, parsed as text without
executing the scripts, and checked row by row. Unique original LC names by
sector: 19,970 / 19,973 / 19,973 / 19,967; no ambiguous product revisions
within these indexes. The union contains 44,318 TICs, 20,531 with ≥2 sectors
and 12,078 in both S14/S15. This is the unfiltered native index frame, **not**
the specified TGLC/Kepler sample; 20,531 is not 10,000 calibration units.

After freezing the deterministic first-256 SHA-ranked S14/S15 sample and
its manifest, one official MAST TIC request returned exactly 256 distinct
rows; 30 nominal positive KIC associations, 255 Gaia DR2 identifiers,
and no duplicate nominal KIC or Gaia ID among the nonmissing IDs. Three
TIC rows have split/duplicate dispositions; none are among the 30 nominal
KIC associations. Two official NASA TAP requests on those 30 public nominal
KICs returned 10 unique DR25 stellar records and two cumulative-KOI hosts.
Of the 10 DR25 records, only four have complete search metadata for all
14 transit durations (all timeout flags zero); four have a noncomplete
summary and two a missing summary. All four complete records have no
cumulative KOI; only three also have explicit zero DR25 TCE counts.

For those three, Kepler dataspan is 1458.931 d, duty cycle range 0.6968–0.8733,
nominal MES thresholds 7.1 at all 14 durations; median DR25 1.5/3/6 h CDPP is
54.809/44.417/42.129 ppm. These are historical Kepler measurement summaries,
not estimated Hunter sensitivity or null truth. The ten nominal TIC–KIC
coordinate separations before epoch propagation are 0.0362–0.1447 arcsec;
these alone cannot certify source identity. The observed pilot yield is
3 / 256 for the strict historical no-KOI/no-TCE/search-complete metadata
predicate, **0 / 256** for independent terminal-null eligibility. Do not
extrapolate that outcome-dependent pilot into a certified population size.

Raw official response bytes and full public index manifests are retained
in the research workspace; the public commit contains only the code,
hash receipts, and aggregates. No selected target identifier is published
and no protected roster or photometry was accessed. The pilot establishes
a feasible public adjudication path with low observed yield in this
particular native frame. Any follow-on must establish cross-catalog source
identity including alias/aperture conflicts, target-specific completeness
and adequate independence before Hunter calibration. It cannot certify
FAP or transfer Kepler detection statistics. The previously frozen design,
97.5% criterion, and production engine remain unchanged.
