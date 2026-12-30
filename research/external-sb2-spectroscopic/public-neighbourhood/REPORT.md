# Complete finite Gaia DR3 neighbourhood acquisition (public SB2 catalogue)

Used the distinct documented MAST [GaiaDR3.Crossmatch API](https://mast.stsci.edu/api/v0/_services.html) on all 221 public source catalogue coordinates, not a private subset or protected membership flag. The nominal cone is 60 arcsec: a bounded preliminary field-source screen, explicitly not a physical PRF boundary or a magnitude-based exclusion. All seven distinct pages returned HTTP 200; exactly 6,525 unique ordinal/source pairs, 28,827,961 bytes, no repeated page requests, no magnitude cut or neighbour-count cut. The initial local pagination assertion incorrectly equated paging.rows (page length) with rowsTotal; documented complete page 1 was reconciled from preserved original bytes with no additional request, then only pages 2–7 were dispatched. Page metadata, row counts, source IDs, query coordinates and independent haversine separation checked. Maximum absolute provider-vs-independent distance residual 1.77e-9 arcsec. All 221 query centers have their exact original Gaia source ID as the self match. Distinct from the prior TAP request marked OVERFLOW; this complete crossmatch corroborates the exact source records and the finite neighborhood, without purporting to retroactively fix the earlier provider status.

The 221 self records have 5,967 numerical values compared to the prior TAP source rows: 3,384 pass the pre-existing strict 1e-10 relative-or-absolute reproducibility check, 2,583 differ at the serialized decimal precision, **all 5,967 have identical binary32 representations**. Double fields such as RA, Dec, parallax, proper motions and G flux are exactly equal in these responses. The maximum differences per field are explicitly recorded, not silently accepted as binary64 parity. All 221 duplicated-source flags agree and 442 RV fields remain absent. The public Gaia source data model distinguishes float from double; no astrometric covariance threshold is relaxed.

## Frozen 135 public SB2 systems

| Metric | Count |
|---|---:|
| Other Gaia sources within 60 arcsec | 3,174 |
| Hosts with one or more within 21 arcsec | 91 |
| Hosts with one or more within 42 arcsec | 129 |
| Hosts with one or more within 60 arcsec | 134 |
| Hosts with equal/brighter Gaia G neighbour within 60 arcsec | 0 measured |
| Hosts with missing neighbour G flux | 6 (10 individual neighbours) |

Closest nominal neighbor 2.44 arcsec; median nearest measurable neighbor distance 13.77 arcsec. Median summed **measured Gaia G-band** neighbor-to-host flux ratio 0.00719, maximum 0.59696 within the finite cone. These are ratios before throughput/aperture weighting, not TESS-band contamination or false-positive probabilities; stars with unknown flux and outside-cone sources are not bounded. Fainter stars may generate a false transit; therefore zero measured brighter neighbors is not a clearance. No source was removed and no target promoted. Independent SQL aggregate counts agree and both complete audits are byte-identical. Exact 221 source ID self matches and all source observations are available as local raw pinned public responses. No protected membership check, no photometry, no new private roster release.

The next necessary evidence is the original TPF aperture and per-source detector projection/PRF with color-dependent TESS flux, including a justified bound on off-stamp contamination. A small outcome-blind **development** pilot can be preselected on actual aperture/PRF availability without using the candidate outcomes; it cannot be claimed as an independent calibrated null cohort. FAP/FPP/NFPP remain unavailable. No APK, no production or protocol change.
