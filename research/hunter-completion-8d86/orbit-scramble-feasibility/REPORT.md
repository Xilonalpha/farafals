# Feasibility of orbit-scrambled controls for Hunter

A recent external NEMESIS II preprint
(https://arxiv.org/abs/2611.21758, November 2026, section IV.2.3) describes
pixel-frame orbit exchanges in 20,345 searched star-sectors, generating
6,310 TCEs; 6,248 remained after known-host exclusions, and 37 escaped
its false-alarm tests. These are candidate-level efficacy observations
under TLS/LEO-Vetter and cannot be transferred into Hunter's target-level
terminal FAP. The authors explicitly note limitations for strictly
periodic stellar signals; the MAST dataset is promised upon publication,
not established as an independently qualified Hunter null population.

Original MIT-licensed source inspected, Git tree
bc7312ecd6785fc98c53fc7351dc2da20df99205, pipeline.py blob
19781ad890e61a8233b9cb540b171665e27b5a02, raw SHA-256
932628d258be5966ed9547194887fc60b7cd980f834fdffe00ef3456b8ac3857.
The two-orbit function (lines 14638–14763) exchanges FLUX and FLUX_ERR
prefixes, NaN-fills unmatched rows, retains destination QUALITY, and leaves
TIME unchanged. Its orbit-boundary table (11474 ff.) currently covers S1–92;
S97 and S98 raise ValueError. Official DRN 132 and 134, table 1,
document four physical orbits in each of these extended sectors. The
older official convenience CSV ends at sector 42 (SHA-256
c65330d487b20c220d6c9ba7c6573a0cf32cb21c465bb399e707571a2ad8aefc).
Consequently the published two-orbit procedure cannot be ported unmodified.

Following the bounded plan recorded in PLAN.json before computation,
the pinned original source function was executed on a strictly synthetic
commensurate box (period 2.5 days, equal block displacement 20 days).
All 24 in-box samples and the entire 160-sample synthetic flux vector
were unchanged. This is a counterexample to universal signal destruction,
not astronomical observation.

Next, a timing-only four-orbit generalization was evaluated on four
already conserved, hash-verified native TESS FITS products of the two
public regressions used in cdfbc30e. The exact DRN cadence bounds assign
all finite QUALITY=0 rows to their correct physical orbit. For each of
the eight existing official event geometries, the nine nonidentity
four-orbit derangements were enumerated; no flux was shuffled and no
Hunter search was performed. The synthetic box uses the previously bound
official period, epoch and T14; QUALITY is used only as a timing/flag
proxy, not as the full Hunter scientific validity mask.

* 15 of 72 geometry comparisons retained at least one donor box row at
  the original event clock (with both donor and destination QUALITY=0).
* For TOI-270 sector 97 TCE 3, 114 / 403 such donor box rows remained
  aligned (28.28784%) after the paired swap [2,1,4,3].
* For TIC 231717326, maximum aligned fractions were 1.14473% in S97 and
  8.97227% in S98.
* Across all four products, 1,146–2,170 mapped rows per permutation had
  differing donor/destination QUALITY=0 status.
* Zero alignment at the original phase does not imply absence of
  detectable signal at another epoch, period, harmonic or adaptive route.

Two script runs are byte-identical. This result is an explicit limitation
of orbit-exchange feasibility for a certified null generator, not a
computational search failure or estimate of real recovery, false-alarm
rate, FAP, FPP or NFPP. The experiment is stopped at its predeclared
budget. Do not deploy the proposed four-orbit variant; the full joint
null law and external validation remain necessary. No protected
identities or new photometry were accessed, no thresholds changed, and
no production code was modified.

Primary sources:
- https://arxiv.org/html/2611.21758v1
- https://github.com/daxfeliz/NEMESIS
- https://archive.stsci.edu/missions/tess/doc/tess_drn/tess_sector_97_drn132_v01.pdf
- https://archive.stsci.edu/missions/tess/doc/tess_drn/tess_sector_98_drn134_v01.pdf
