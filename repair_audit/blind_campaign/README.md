# Blind native-cadence MAST pilot

Pilot on the SINTESYS Kotlin source from `e049660ae39d51beebd824f571fc4fced619fd3f`. This is a reproducible engine exercise, **not an autonomous Android campaign, a FAP calibration, or a claim of discovery**.

## Cohort and blinding

* Known positive: TIC 110996418 / TOI-5171.01, sector 46, with the archived Exo.MAST single-sector TCE. Only the TIC and sector were supplied to the engine.
* Negative for the planetary interpretation (not a no-signal control): TIC 53847727 in sectors 17, 57, and 84, a published eclipsing binary with period 3.01104795 days; its half-period is a known alias. See the [published EB study](https://www.mdpi.com/2624-8174/8/4/81).
* Index-selected targets: before any catalog query, from the official sector 46 two-minute light-curve roster, restrict to TICs with exactly one product listed, excluding the fixed reference TICs. Take the two numerically smallest digests of SHA-256(seed || ASCII decimal TIC). The fixed seed and snapshot hashes are in the manifest; 19,996 entries were eligible and TICs 46362153 and 95846542 were selected in that order. This is independence from ephemerides at selection, not evidence that the star is uncataloged.

The [STScI bulk scripts](https://archive.stsci.edu/tess/bulk_downloads.html) identify authoritative MAST products; [NASA's TESS light curve documentation](https://heasarc.gsfc.nasa.gov/docs/tess/LightCurveFile-Object-Tutorial.html) describes the FITS time and photometry columns. The original, unphased time series goes to the same functions used by SINTESYS: FITS parsing, PDCSAP, quality zero, native-cadence detrending, box least squares, and audited residual search. The initial period interval is 0.5 days to the smaller of 30 days or 90% of the usable baseline; residual search uses the underlying engine's normal gates. The harness compiles an extracted source slice and the production transit-shape source as JVM Kotlin; it does not exercise Android WorkManager, automatic TIC selection in the app, UI, Gaia/pixel-level vetting, all TESS sectors, or survey completeness. Neither catalog period nor epoch enters the detection JVM.

## Observations

Four stars, four distinct sectors, six target-sector products: 115,895 raw FITS rows, 94,755 quality-filtered and analyzed native two-minute cadences. Five of six detector executions emitted the internal `SIGNIFICANT_TRANSIT` flag. That label is not a classification or probability; the repeated EB alias demonstrates why.

* TIC 110996418 S46: 15.7994975745 d and 2559.0927740894 BTJD compared with archived 15.7805196670 d and 2559.0996774538 BTJD. The differences are about 27.3 minutes in period and 9.94 minutes in epoch. This is known-signal recovery from two transit epochs, not a new planet. The 13.7979746832-d residual is unvetted and is not promoted, nor treated as an independently confirmed signal.
* TIC 53847727: 1.50542, 1.50598, and 1.50618 d across 17/57/84, close to half the published EB period. It is rejected for promotion as a new planetary candidate.
* TIC 46362153 S46: 1.8547088171 d, 2553.9865337150 BTJD, and 430,346 ppm depth. NASA Exoplanet Archive TOI and confirmed-planet queries returned no rows, but Exo.MAST listed five TCEs, including a sector-46 TCE. The S46 TCE_1 reports 1.8555546999 d and 2552.1215957790 BTJD. The next predicted archived transit is 2553.9771504789 BTJD, 13.51 minutes from detection, with a period difference of 1.22 minutes. This is a known-signal recovery despite empty TOI/confirmed-planet results.
* TIC 95846542 S46: no significant transit by existing detector gates; strongest SDE-like score 2.272. No validated candidate. The NASA Archive TOI and confirmed-planet queries returned zero rows, Exo.MAST returned an empty TCE list, and the ExoFOP CTOI snapshot (5,139 rows) returned zero TIC matches. This is a limited catalog snapshot, not evidence that no other archive contains this target.

The ACF columns show descriptive Pearson correlations and number of pairs at lags of 2, 10 and 60 min, with timestamp matching tolerance 18 s, excluding intervals within one full fitted duration on either side of the nearest predicted event whenever the engine returns a finite ephemeris. These are detrended out-of-event diagnostics, not a model of stationary independent noise. For TIC 95846542 the 2-min coefficient is 0.381, illustrating persistence even without a periodic flag.

**Zero new candidates promoted.** No synthetic observations. No null population, independent sector vetting for a new event, or trials-weighted probability is claimed.

## Replay

From repository root, with Python 3, `curl`, Java, and `kotlinc` (tested with Kotlin 2.0.21):

```sh
python3 repair_audit/blind_campaign/replay.py /tmp/sintesys-blind-pilot \
  --frozen repair_audit/blind_campaign/blind-manifest.json
```

The output location receives the index sources, FITS, and all evidence. Live catalogs may change; compare to the pinned snapshot `catalog-lookups.json` and distinguish unavailable service from no rows. The FITS and roster are not bundled; `--frozen` rejects changes to index and product hashes or selection. At any commit other than the original, the frozen source hashes must still match; a changed engine needs an explicitly separate replay. `blind-results.tsv` contains per-product observations.
