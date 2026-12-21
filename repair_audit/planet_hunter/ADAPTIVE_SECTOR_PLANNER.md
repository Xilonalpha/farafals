# Data-driven multisector planning

The **Adaptive (10 → 11)** option is opt-in. Unlike the pre-existing fixed
profiles, the selected FITS set can vary by target. The two starting sectors
are a live STScI index intersection, not a cut on measured flux. For that
cohort, the planner consults the bundled SPOC 120 s archival index
([source manifest](../lot120/sources.json), sectors 1–100). This is a fixed,
coverage-limited metadata snapshot, not a live complete TIC census.

Given validated seed products, other indexed products are selected by distance
in sector number to a same-side seed, then ascending sector number to break
ties. The first held-out seed fixes the chronological boundary: the discovery
group cannot contain this or any later sector. The original seed products
take precedence over the snapshot. Same-sector duplicates never produce
extra weight; ambiguous supplemental products are not selected. No flux,
period, epoch, candidate score, or validation score chooses the split. At most
four FITS files are selected per target; the snapshot parser scans fixed shards
for up to 24 queued TICs at a time, retaining only those TICs. There is no
repeated trial of alternate splits. All selected FITS still have to pass
the normal product identity, chronological, duplicate SHA, cadence and
photometric quality gates. The plan receipt includes source, policy, selected
sectors, indexed sectors and ambiguous sectors. The existing per-file
receipts retain the exact photometry hashes.

JVM checks cover real snapshot membership and the deterministic planner, not
FITS recovery or Android packaging. The real L 98-59 benchmark split
(S9+10 → S11+12) is also chosen by the planner from its S10/S11 seeds.
TIC 259377017 reproduces the separate TOI-270 engineering benchmark split when
explicitly seeded S4/S5 in the test. That is not a second dynamic UI option,
and the TOI-270 v2 challenge was not an accepted detection. The dedicated
Android suite checks that the real resource is packaged and readable by the
app class loader. This option does not calibrate a false-alarm probability.
