# Localization evidence: scientific screens and dialogs

Baseline was integration-rc123 `ccede46ba783a69912671adafcfebd319e3ef0b7`.
The patch concerns EN / RO / IT / DE. It changes display text; data-source IDs,
URLs, scientific inputs/scoring, observation values and export contents are
unchanged. This is **not** a declaration that language coverage is exhaustive.

| Surface | Inspection / correction | Remaining proof |
|---|---|---|
| Terra: Asteroid Defense | Source-audited the four feed buttons, no data / busy / failure / success text; translated exact and dynamically formatted refresh/received/updated/preview labels, and app-generated four scope and two risk-row shapes. Provider values and unknown strings are preserved. | Android renders in all four languages; actual provider response/UI capture and long-label layout. |
| Terra: GWOSC | Validated baseline labels against exact dictionary, then localized official detector list, bound prefixes, strain header/count, input/official-link errors. GPS, detector names, exact values/limits and calibrated trace untouched. | Popular and unavailable event variants, plotting and exports in Android. |
| Terra: JPL/ESA ephemeris and NOAA | Added the ESA axis/uncertainty labels with indexed values, ESA pending label and explicit NOAA source label. Existing coordinate/unit strings preserved exactly when scientific notation. | Physical UI actions and live confirmations in all languages. |
| Archive / Dashboard | Fixed missing band label embedded in populated catalog rows. Existing distance/dimming/temperature/method rules and Dashboard HTML language branches inspected statically. | WebView populated/empty/error captures; all tooltips and native/browser fallback controls not certified. |
| XILON | Fixed FITS sector label and local Spark engine heading; sampled source and reference identifiers are language-neutral. | Other XILON states, provider traces, and Hunter (separate patch) not signed off here. |
| Deep Hunt / TSM | Restored the “not a measured observation” caveat in IT/DE for both TSM and ESM. Exact dictionary and line-by-line lookup already handle the compound panel text. | No emulator verification of chart or dialog wrapping. |
| Investigations / Research Archive | Inspected source label patterns; core rules already cover the sampled source counter, anomaly IDs, expected/observed, domains, anticipated outcomes and deletion confirmation. | Other dynamic events, generated/source text, native keyboards and font scale remain separate. |
| Advanced Discovery / Mount / Photometry | Sampled remaining scanner hits. Existing exact keys already cover native protocol guide and numbered cable instructions when the full sentence/line reaches the translator; product/mission names, fields, coefficients and values are not automatically translation gaps. | Live hardware and all Advanced Discovery modes/labels, as well as chart and assistive-technology states, are not certified by this patch. |

`check-localization.py` remains a literal-site preflight; it misses interpolated
text and has false positives for abbreviations, emoji, multiline string
concatenation, and Compose-to-HTML boundaries. Tests invoke the actual production
translator/formatters for the changed labels without pretending to have exercised
Android rendering. Keep observational values, FITS/header keys, ICRF/TDB/UTC,
instrument names and original provider payloads separate from localized labels.
