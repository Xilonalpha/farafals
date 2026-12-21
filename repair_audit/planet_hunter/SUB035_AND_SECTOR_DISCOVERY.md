# Short-period diagnostic and archive inventory

Neither tool changes the Android candidate gate or the app's validated sector roster.

## Blind TOI-6324 b replay (TIC 372207328)

- Input discovery: public STScI
  [sector 77 script](https://archive.stsci.edu/missions/tess/download_scripts/sector/tesscurl_sector_77_lc.sh)
  and [sector 78 script](https://archive.stsci.edu/missions/tess/download_scripts/sector/tesscurl_sector_78_lc.sh).
- Raw FITS: pinned official MAST file names and SHA-256 in `replay-sub035.py`.
- Search: sector 77, 120 s SPOC PDCSAP, quality zero, current production detrending
  and BLS, diagnostic range 0.20–0.35 d with 3,142 points. This range contains the
  cited target but is not a new lower limit for the production pipeline. The fit
  does not take any published period or epoch. Sector 78 is checked only after
  the fit, with fixed predicted epochs. The published orbital period is 0.2792210 d
  ([NASA Exoplanet Archive](https://exoplanet.ipac.caltech.edu/overview/TOI-6324);
  [Lee et al.](https://arxiv.org/abs/2502.16087)).
- Outcome: blind period 0.2792256195 d; SDE 13.4654; discovery support 3,
  held-out support 4 of 64, verdict PARTIAL, phase control hits 0.
  This is a known-planet diagnostic recovery of its period, not operational
  independent validation or calibration. The present holdout gate correctly
  does not pass. Phase controls share the same data and cannot establish FAP.

Run from repository root with Kotlin 2.2.21 and JDK 21:

    python3 repair_audit/planet_hunter/replay-sub035.py /tmp/toi6324 --kotlinc /path/to/kotlinc

## Dynamic official sector index discovery

    python3 repair_audit/planet_hunter/audit-tess-sector-index.py
    python3 repair_audit/planet_hunter/test-tess-sector-index.py

The read-only inventory parses exact HTTPS STScI LC links and emits page
digest, retrieval time, and deduplicated IDs. The 21 December 2026 run listed
110 links: 1–109 plus 1751 (page SHA-256
`d689f253779f1a7803f13408132699abe81ac005a4fb0e3acfa4d233cdeb4dcb`).
Sector 1751 is the special [Comet 3I campaign](https://archive.stsci.edu/contents/newsletters/june-2026/june-hlsp-update)
and its identifier is not a timestamp. The listed LC scripts are not proof
of a particular target's valid cadence, FITS availability, or chronological
coverage. Do not feed this list into the current numeric-seed Android planner
as if it were chronological. An operational dynamic planner must validate FITS
time spans and products, including special observing campaigns, with separate
coverage and pending-status reporting.
