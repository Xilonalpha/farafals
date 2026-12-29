# Complete retrospective reconciliation of the 22 incomplete reference targets

This is a custody/adjudication check of already preserved scientific
evidence, not a new experiment, new cohort or calibration. The exact
reference checkpoint and geometry hashes are enforced in reconcile.py.
Read only the authorized original REFERENCE-QUEUE, reference replay
A/B and product rows, 27 archived native-unusable receipts, and the one
existing isolated reference retry audit. All individual receipts were
read and SHA-256 verified against the original manifest. No identifiers
are published. No new network query or FITS acquisition, no protected
identity/photometry/outcome, no production or thresholds changed.

The 22 incomplete targets are exactly the complement of the 9,978
scoped reference replays. 21 targets have 27 native products rejected
before Kotlin replay (15 targets one product, six both). Each had two
successful byte-receipt transfers, not 27 network failures. 25 original
validation messages explicitly recorded a nonpositive PDCSAP median;
the two generic initial assertion outcomes were separately re-audited
in the original preserved evidence and also have verified nonpositive
PDCSAP medians. Thus all 27 are unusable for the frozen flux
normalization. In the 25 individual receipts with SAP median available,
none has positive SAP median either. No replacement photometry inferred
for the two remaining products. Re-downloading the same original
bytes is not a remedy and no source is a certified null.

The remaining target has both native products admitted, but not a
scoped replay. Its earlier isolated exact-JAR replay already identified
the cause: side A detrended 12,150 measured rows to 613; side B detrended
12,485 to 191, below the frozen 200 retained-row guard. The original
A and B diagnostic receipts and full retry audit confirm this; the
separate A-only DETREND-CAUSE file showing GUARD_NOT_REPRODUCED refers
to A and does not contradict the B failure. Both exact original FITS
SHA values match the reference geometry. No numeric endpoint was
produced. Do not mark the case a false positive, true negative or
independent null. No need to retry the already reproduced failure or
relax the guard. A different signed-flux analysis would be a different
calibration family and is not authorized by the frozen protocol.

All 22 accounted for individually in private, with aggregate-only
reproducible output. Reruns byte-identical. Zero certified nulls added;
the existing 9,978 scoped results remain observed operational
precursors, not an independence or FAP certificate.
