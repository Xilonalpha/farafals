# Published instrumental vetting of the frozen public two-era frame

The exact seven single-sector SPOC release notes acquired in the preceding lot contain real target-specific warnings and a newly documented 2026 shared instrumental regime. We used the complete existing 6,406-source /14,869-pair public frame, unchanged five CDPP strata and original nine CDPP files, without reading any protected identity or photometry.

## Per-target flags

Independent extraction from the original authenticated PDF prose (S31–34) and separate 2-minute/20-second table columns (S105–107) verified all listed 2-minute no-light-curve IDs are absent from their sector CDPP tables. Listed 2-minute aperture/blend warnings are present in those tables. There are 20 warned star-sector visits on 14 public-frame stars, affecting 30 pairs. None of the 25 frozen 50 ppm-context hosts has an explicit per-target warning in the *available* DRNs. This is not a clean aperture certificate: 38 of their 52 pairs include S108 or S109, whose DRNs are not yet listed, and the available notes do not enumerate all contamination. Across the whole frame, 8,629 pairs lack a DRN on the late side. No targets removed.

## 2026 shared pointing systematics

The official S106 and S107 release notes (DRN144 and DRN145, sections 1.2 and Appendix A) describe correlated pointing excursions associated with ACS 5.11, triggering erroneous SPOC TCEs; affected cadences receive the manual-exclude QUALITY bit 8. The flagging criteria changed between these two releases. Stated science time flagged: S106 3.39 of 25.43 days (13.33%); S107 2.03 of 28.07 days (7.23%). These are published sector-level durations, not measured per-star coverage or a claim that all retained cadences are clean.

The regime is relevant to 4,453 star-sector visits on 3,108 public-frame hosts, comprising 5,230 A/B pairs. It affects 13 of the existing 52 nominal 50 ppm pairs (eight of 25 hosts) and 66 of 302 nominal 80 ppm pairs. The hypothetical 14 complete transit centers per sector used for CDPP context must not be interpreted literally without the individual quality masks and actual temporal coverage. A shared physical mechanism is evidence against an unverified independent-noise assumption; it does not demonstrate statistical dependence of final Hunter outcomes, because no fresh outcomes have been examined.

The exact current research-branch Kotlin source, Git blob 43eb0af55c906f971b8fb54661d3759a6c3fb89a, rejects any nonzero 64-bit quality word before detrending, rejects unknown quality decoding and refuses unverified quality for Hunter admission (lines 203, 1086–1092, 1131 and 1266–1273). Manual-exclude 128 is therefore rejected, without a change to the engine. This is a source-authenticated control-flow check, not an actual S106/S107 FITS replay. It cannot certify residual correlations or timing coverage.

All exact public intersections and pair counts agree with the independent SQLite joins; both recalculations are byte-identical. This establishes concrete necessary observational adjudication evidence, not certified nulls. Retain the distinct instrumental regimes and actual flag masks in future predeclared validation. No new threshold, no new model, no selection changes, no APK, no FAP/FPP/NFPP.

Official sources: [TESS data release notes](https://archive.stsci.edu/tess/tess_drn.html), [Sector 106 DRN144](https://archive.stsci.edu/missions/tess/doc/tess_drn/tess_sector_106_drn144_v01.pdf), [Sector 107 DRN145](https://archive.stsci.edu/missions/tess/doc/tess_drn/tess_sector_107_drn145_v01.pdf).
