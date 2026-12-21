# Follow-up against 5035cfa (21 December 2026)

This is a candidate, not scientific release approval. Source-level review is
scoped to the listed changes; the full semantic audit is not closed.

| Scope | Evidence and shipping status |
|---|---|
| Discovery-only period/epoch fit, orbital-cycle aliases and covariance | [Nine real TESS FITS and fixed temporal holdouts](../planet_hunter/MULTISECTOR_ORBIT_REFINEMENT.md). No known period/epoch supplied. No target passed the new trials under frozen gates; keep out of production alerts. |
| Correlated noise and fully overlapped contacts | [Independent later sector, innovation whitening, injected 75 ppm and wrong-phase controls](../planet_hunter/DISCOVERY_OU_TRANSFER.md). An OU improvement in training did not generalize to one holdout. Simultaneous fixed templates preserve otherwise masked samples but are not a physical fit for intersecting projected disks. No sensitivity curve, independently estimated false-alarm rate, or new probability. |
| Circumbinaries | [Kepler‑47 early covariance/late timing diagnostic](../planet_hunter/OVERLAP_AND_CIRCUMBINARY.md). Measurement-only error from a misspecified linear fit is not a calibrated forecast. The TOI‑1338 physical forecast negative remains valid; no independent new photodynamic calibration. |
| Disk-backed science/UI | [NASA period–radius joint density](NASA_DISK_DENSITY.md) runs on the production snapshot reader with constant-size aggregate state; 16 isolated JVM tests. Full mixed-catalog joins, remote resume, visual capture and restartable aggregate remain open. |
| JPL and catalogues | [Subdaily fixed-grid geocentric VECTORS](../catalog_limits/HORIZONS_DAILY_RESUME.md) in the repository path; 97 official rows and exact resume equivalence, 18 isolated JVM tests including independent scope checks. No change to ESO UWS, no new validated SIMBAD route. [SIMBAD evidence](../catalog_limits/SIMBAD_LIVE_503.md) describes the source failures. |
| Roman | [Two real matched commissioning detector frames](../roman/README.md), different admissible mask, not independent astrophysical observations, contrast validation or discovery. |
| CI | [Exact commit queue and log diagnosis](../final_release/CI_QUEUE_2026-12-21.md). Restored a stale test fake signature and added real validation commands to existing gates; no disabled tests. Separate exact-SHA Android/visual/international gates still required. |
| Sector-coverage claim | The production planner has explicit evaluated-grids-only scope. The three-target study is a frozen case study, not validation across all metadata-eligible TESS sector/cadence combinations. No promoted candidate and no new FAP. |

Do not treat independent numerical controls as an App/Play permission, an
Android visual pass, or external review. Do not sign or publish from this
result alone.
