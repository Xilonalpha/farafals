# Public SPOC difference-image evidence: scoped event reconciliation

The four sector-specific public DV XML files were selected from MAST's official
S97/S98 DV bulk indexes for the two already examined public regressions
(TIC 231717326 and TOI-270). The scripts were read as text, never executed.
All four XML requests returned HTTP 200; their exact original bytes are
preserved with both original public indexes in SPOC_DVR_ORIGINAL_PUBLIC.tar.gz (SHA-256
90f613c892f2bbc5d467a83a7044af6be927aaa18201b8f5d05f09c2d6d3a482).
No raw cadence photometry or protected cohort was fetched or opened.

The audit binds 8/8 event-specific records to their TIC, single-sector
span, TCE number, fitted period, duration and depth (exact binary64 equality
for these three quantities), MES (within 0.00001) and observed transit
count. In contrast, 5/8 previously archived Exo.MAST primary headers refer
to a different sector. The event data headers, not those primary headers,
are used for binding. All eight fitted XML epochs differ from the DVT event
headers by 1.979 seconds; this offset is preserved rather than silently
treated as zero or applied to other products.

All eight images are genuine archived SPOC difference-image summaries,
121 unique pixel rows per event, 968/968 finite in/out/difference triplets.
Difference flux equals out minus in within stored rounding (maximum
absolute residual 0.08149); diagonal uncertainty arithmetic agrees to
2.70e-6 absolute. This does not establish a pixel covariance model.
All eight SPOC quality metrics are marked valid, range 0.94574845–0.99889755.
The official summary offsets (arcsec) relative to TIC are:

| target | sector | TCE | offset | uncertainty |
|---|---:|---:|---:|---:|
| TIC 231717326 |97|1|0.34048|2.50222|
| TIC 231717326 |98|1|0.10659|2.50093|
| TOI-270 |97|1|3.58252|2.51408|
| TOI-270 |97|2|2.86058|2.53037|
| TOI-270 |97|3|2.43329|2.74438|
| TOI-270 |98|1|1.27045|2.52537|
| TOI-270 |98|2|4.38882|2.62200|
| TOI-270 |98|3|1.56448|2.68972|

For TIC 231717326, the reported PRF-fit CCD centroid is 0.06014 and
0.02064 pixel from the previously propagated nominal target positions in
S97 and S98, versus 0.85032 and 0.83803 pixel from the specific previously
identified Gaia neighbour. This supports the on-target interpretation
of the known SPOC event, but is a conditional comparison, not a proof of
source exclusion, planet confirmation, or an independent exposure.
The two sectors are not pooled assuming statistically independent errors.
The SPOC systematic-inflated summary errors are retained separately from
the small per-sector fit errors. The eight XML EB flags are false; they
are not ground truth or justification to weaken Hunter's own safeguards.

Two independent script runs were byte-identical. No local FAP, FPP or
NFPP is inferred or transferred, no unknown candidate is promoted,
and no production code or threshold is changed. The actual XML quantities
belong only to each exact historical SPOC event. This evidence supplements
the earlier LC moment diagnostic; it neither substitutes for all-source
PRF/flux bounds nor certifies independent nulls.

Official references:
- https://archive.stsci.edu/tess/bulk_downloads/bulk_downloads_ffi-tp-lc-dv.html
- https://archive.stsci.edu/files/live/sites/mast/files/home/missions-and-data/active-missions/tess/_documents/EXP-TESS-ARC-ICD-TM-0014-Rev-F.pdf
- https://arxiv.org/abs/2103.12538 (Guerrero et al., centroid uncertainty)
