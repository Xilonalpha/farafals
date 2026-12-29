# Historical Kepler ephemerides projected onto TESS reference observing hulls

This extends the preceding source-identity audit to all 149 KOI events associated with 138 reference targets, without raw photometry or private identifiers in output. The new official NASA cumulative-table snapshot includes asymmetric timing uncertainties. All 9,564 rows match the previous snapshot's exact KOI ID, KIC ID and central P/epoch/duration. The public CSV is conserved compressed with its exact original SHA-256.

Kepler epoch BJD-2454833 (NASA column documentation https://exoplanetarchive.ipac.caltech.edu/docs/API_kepcandidate_columns.html; Kepler manual https://archive.stsci.edu/kepler/manuals/KDMC-10008-001%20Archive%20Manual.pdf) converts into TESS BTJD BJD-2457000 (https://heasarc.gsfc.nasa.gov/docs/tess/Target-Pixel-File-Tutorial.html) by subtracting 2167 days, in the common barycentric TDB time convention. The input archive supplies 19,973 byte-provenance receipt hulls (first and last admitted time metadata) out of 20,000. The interior actual cadence masks are not present in this assessment.

For every event use exact rational interval inequalities for positive and negative integer cycles. A center is called possible if the interval of E+nP over the rectangular box of individual published asymmetric errors intersects the observation hull. An all-box center is inside the hull over that entire box, conditional on a linear ephemeris and those component ranges. The box is illustrative, not a simultaneous calibrated confidence interval, and ignores unmodeled transit timing variations and systematics. It does not prove a transit was observed. Duration is required finite and positive for a usable central ephemeris, but this experiment counts centers only, not ingress/egress coverage or duration uncertainty overlaps.

The confirmed event has zero nominal centers in A and one nominal center in B; this remains true for all parameters in the illustrative box. Thus this cross-mission confirmed host is not evidence that the actual two-sector Hunter periodic validation had sufficient transits. No raw-data claim or candidate classification follows.

| Historical disposition | Events | Evaluable uncertainty in both hulls | Nominal >=1 center each hull | All-box >=1 center each hull | All-box >=3 centers each hull |
|---|---:|---:|---:|---:|---:|
| Candidate | 125 | 122 | 73 | 72 | 47 |
| Confirmed | 1 | 1 | 0 | 0 | 0 |
| False positive | 23 | 21 | 11 | 10 | 8 |

Three candidate and two false-positive event ephemerides lack valid signed timing errors; retain as unknown in the uncertainty analysis. The median full timing-box width at the corresponding hull midpoint is approximately 248 min for candidates, 80 min for false positives, and 2.875 min for the confirmed event. Extreme values may be many days; historical orbital periods cannot be treated as exact. The counts above concern distinct cataloged events, not independent hosts or valid observations. In particular 55 events have at least three all-box centers in each hull, but actual admitted data, depth, source, transit shape and timing have not been independently checked.

96 independent signed-cycle rational test cases verify the interval formulas by enumeration; both complete metadata passes are byte-identical. This establishes the next event-specific adjudication priority without revisiting campaign photometry or changing the frozen protocol. No new null controls, FAP/FPP/NFPP, protected access, production changes, or discovery claim.
