# Mandatory Exo.MAST cross-identification for Hunter

- Sources: [STScI Exo.MAST API documentation](https://exo.mast.stsci.edu/docs/getting_started.html), [official TIC 231717326 TCE list](https://exo.mast.stsci.edu/api/v0.1/dvdata/tess/231717326/tces/), and [Sector 64 TCE 1 metadata](https://exo.mast.stsci.edu/api/v0.1/dvdata/tess/231717326/info/?tce=1&sector=s0064-s0064).
- The public JSON responses for the listing and the eight event/sector pairs are preserved verbatim in `app/src/test/resources/hunter/tic231717326`. The Sector 64 response SHA-256 is `f3d30ec597153a68cd53de39fc8848a6c7e69762dd8ab3328a9aa3fa3b648145`.
- The worker compares only after its existing FITS, signal and held-out gates. It requires the event-specific DV header TIC, TCE and sector span, days and BTJD/TDB reference. The DV primary header can legitimately refer to another sector and does not provide the event ephemeris used here.
- The operational cross-identification rule is documented in `HunterTceMatcher`: 1:1, 2:1, 3:1 and reciprocals, 1% relative period prefilter, duration-based phase tolerance (bounded by 10% of the shorter period) and drift over both observed sectors. This is a conservative identification heuristic, not a significance calculation, confirmation, or a completeness claim. A no-match outcome is scoped to the sources consulted and these criteria.
- Outcomes distinguish a redetected TCE (even when its host is listed elsewhere), a TOI host with an unmatched unconfirmed signal, a host with a confirmed planet but no signal identification, and no counterpart. A network or malformed-catalogue failure interrupts classification; there is no alert on partial evidence. A signal with no Exo.MAST match can notify for manual review even if the host has TOIs or confirmed planets; host matches are provenance, not identifications. A matching TCE does not raise an alert. The notification is not a discovery claim. Previously saved legacy entries remain available and their Exo.MAST status is shown as not checked unless reprocessed.
- Deduplication compares the ephemeris and disposition after evaluating the signal. A previous review on the same TIC does not bypass FITS analysis. The 12 newest signal receipts per TIC are retained; the legacy per-TIC record remains readable. This change does not add iterative multi-peak subtraction or guarantee recovery of weaker transits.
- No changes to the FITS detrending, BLS, held-out predictor or veto algorithms. No local FAP introduced.

## Real benchmark

TIC 231717326, Exo.MAST `s0064-s0064:TCE_1`: Sector 64 observations begin 2023-04-06, with period 2.3329365107184397 d and epoch 3041.4553602443275 BTJD. The current pipeline independently reproduced the signal in real 120-second TESS SPOC PDCSAP:

| Sectors replayed | Fitted period (d) | Fitted epoch (BTJD) | Held-out transits | Control hits | Maximum phase difference vs S64 |
|---|---:|---:|---:|---:|---:|
| 64 → 67 | 2.332634189866285 | 3041.454091313337 | 8/8 | 0 | 0.015478 d |
| 97 → 98 | 2.333212502618641 | 3937.281980645283 | 17/17 | 0 | 0.021276 d |

Both matches were 1:1; this is a **redetection**, not discovery or confirmation. These pairs test the production Kotlin FITS/BLS/predictor/matcher on a JVM; they do not by themselves establish Android end-to-end regression. Unit tests cover wrong TIC/epoch, harmonic matches, drift and malformed metadata.

From the repo root, with Kotlin 2.2.21 available:
```sh
python3 repair_audit/planet_hunter/replay-tce231717326.py /tmp/hunter-tce
./gradlew :app:testDebugUnitTest --tests 'com.synthesis.service.worker.HunterExoMastTest'
```

## Autonomous residual mode

Hunter fits each event as a box (period, epoch, duration and depth) in sector A.
After matching a published ephemeris or passing independent validation, it masks
transit windows in A and B without imputing flux or fitting a new ephemeris in B.
The fixed mask uses the fitted box and matching archive ephemerides (Exo.MAST,
or a confirmed NASA Archive ephemeris explicitly in BJD-TDB). A known event can
be masked despite a local control failure, but is not saved as independently
recovered in that case. No source or match failure becomes an unmatched alert.

The search stops if no independently validated or catalogued removable signal remains, if the retained photometry is insufficient, if masking no longer removes at least two cadences in each sector, or if the deterministic grid-work budget cannot fund another pass. The next pass cannot reuse a matching
period/phase harmonic of a previously masked signal. Residual passes require
four covered and supported held-out events, zero off-phase controls with
coverage, odd/even and secondary vetoes, and repeatability in both fixed temporal
halves of B. Half-sector agreement is a robustness check, not an independence
claim. The search limit and all checked passes are explicit; these checks do not
establish a family-wise false alarm probability or survey completeness. The
first-sector fitted ephemeris never changes to improve B support.

| Real MAST replay | Dominant signal | First residual trial | Held-out result |
|---|---:|---:|---|
| TIC 231717326, S97→98 | 2.33321 d, 17/17 | 6.47645 d | Control hit; rejected |
| TOI-270, S97→98 | 5.66009 d, 7/7 plus control hit | 5.68881 d | Partial 4/6; not promoted |
| L 98-59, S9→10 | 3.69245 d, 6/6 | 2.25289 d | Partial 4/9; not promoted |

The real fixtures do not establish a newly recovered companion. Separately,
a labeled synthetic two-signal injection tests that the weaker signal can pass
on an independent segment (6/6), while the null and shifted-phase controls
cannot. No simulated row is written to app results. See the [NASA Kepler
multiple-planet search paper](https://doi.org/10.1088/1538-3873/aaf44d) for the
iterative search precedent; Hunter uses masking rather than implementing TPS.

Old cursors belong to the single-signal scope and are preserved. When each sector
pair next runs, the new versioned cursor scans that roster once, including a
previously exhausted lot, then resumes from its own checkpoint. Old receipts
remain readable and equivalent old alerts are not repeated. The APK upgrade
does not silently enable a disabled schedule. JSON export includes the retained
per-host signal history; CSV exports the selected latest receipt.

CI: `.github/workflows/rc123-hunter-residual.yml` runs JVM unit tests,
live Exo.MAST identity verification plus frozen FITS replays, and a distinct
Android API 35 instrumented replay on hash-verified test-only FITS assets.
