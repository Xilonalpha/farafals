# Zero-centred controls and masked BLS replay

18 December 2026. JVM replay of the scientific search in e150e4b598dba949f1cd088ccc75c751272ef847. No Android build is implied.

## Correction to the record

The original [12,000-search job](https://github.com/Xilonalpha/farafals/actions/runs/50292305537) ran commit 61cdf0a1774c51380687204459a885abd28d0b46. At that revision the engine stored r = flux / median − 1. The block harness computed 1 + sign × (r − 1). Negative signs therefore produced 2 − r. Discontinuities near two in fractional units invalidate the intended experiment. Retain the historical 19/12,000 count only for audit. Discard its interpretation as a false-alarm rate and exclude the legacy 1/1200 result. The corrected harness uses sign × r and verifies magnitude preservation row by row. Global inversion now uses −r.

With the same 120 products and the original Kotlin seed 20261300, the archived null-20261300.txt had 0 flagged products. Replaying the corrected sign convention with the current engine gave 83. This is one paired seed. The other 99 historical seeds have not been rerun. No historical candidate probability should be used.

## Observations

All 179 unique light curves matched the SHA-256 values recorded in the two manifests. All 179 accepted row counts matched. The reference criterion is absolute relative period error below 1% on the first pass.

| Group | First pass flags | Period matches | At least one retained residual | Exact primary period also present among residuals |
|---|---:|---:|---:|---:|
| Initial 59 | 56 | 56 | 20 | 5 |
| Holdout confirmed hosts 60 | 58 | 57 | 18 | 1 |
| Holdout catalog false positives 60 | 48 | 44 | 26 | 4 |

An identical period can recur at a different epoch. Review secondary eclipses, masked transit wings, systematics and aliases before interpreting another signal. The display reports signed phase relative to the earlier epoch, with wrap at half a cycle. The drift statistic checks integer multiples only. It cannot resolve rational commensurabilities or establish a common source.

## Stress tests on the 120 holdout products

Each row uses one transformed light curve per product. The search applies the same first-pass gate, then up to two masked passes. The second count is the number of products retaining any residual, including products with two. No multiplicity-adjusted inference is made.

| Transformation | Flagged | With residual |
|---|---:|---:|
| 6 h signs | 84 | 32 |
| 12 h signs | 70 | 36 |
| 24 h signs | 84 | 38 |
| 12 h signs, historical seed 20261300 | 83 | 34 |
| Global inversion | 14 | 4 |

The first three rows use different deterministic draws. Differences combine block length and random realization. These transformations retain real transits or eclipse fragments, may preserve some harmonics, and disrupt correlations across boundaries. The large counts are evidence against using these controls as a clean noise-only null. They do not measure the false-positive rate of SINTESYS. The pipeline can recover real periodic variability in catalog false positives. SDE and SNR do not distinguish planetary origin. The production thresholds were not fitted to these data.

Future calibration requires a held-out noise population, validation of dependence across time and targets, independent labels, and repeated execution of all selection stages including sector and harmonic choices. Preserve single events separately. The current gate prevents residual searches when the first pass is negative.

## Reproduction

Run `python3 repair_audit/residual_replay/run.py /path/to/fits --download` from the repository root with Kotlin CLI, Java 21 and curl. Omit the download flag for local data. The generator extracts the actual parser, detrending, BLS and residual methods. Only the enclosing JVM class and unused plotting data type are supplied by the harness. Python reads manifests, verifies digests and compares outputs. No Python BLS implementation is involved.

- [Observed records](replay.tsv) contain filename, TIC, sector, accepted count, first period, SDE, flag and comma-separated residual periods.
- [Block records](control.tsv) and [paired records](paired.tsv) contain filename, hours (0 means global inversion), flag, period, SDE and residual count. A zero period and SDE are the engine's censored output for a failed detection gate. Do not rank subthreshold powers from these tables.
- The [first manifest](../rc123_observed/results.jsonl) and [holdout manifest](../rc123_observed/holdout/observed.jsonl) define the groups. A holdout row with a toi field belongs to the catalog FP group.

The local audit included 179 original searches and 895 transformed searches before residual passes. These are repeated analyses of the same observations. No general FAP, new planet or certified ExoFOP submission follows from them.
