# Coherent discovery search and signed, independent-sector transit check

This is an external scientific cross-check, not an instrumented Android test, a new production acceptance rule, a new planetary detection, or FAP calibration. The method is materially different from independently seeding BLS in both discovery sectors and combining local Hessians: **use one discovery seed, then maximize a common period/phase/duration likelihood on both discovery sectors**, so an otherwise unseedable sector can contribute.

## Frozen split and controls

Selection was fixed locally before examining this replay's flux, not filed as a public preregistration. These are known-system benchmarks, with broad period/duration bands chosen from known target classes, not an unbiased survey. GJ 367 holdout S63, LHS 3844 holdout S104, TOI-6324 holdout S85, and the WASP-19 benchmark were not used for fitting or previous reported checks in this repository. TOI-6255 holdout S83 was checked by a preceding method and is a temporal test with no fit input, not a fully untouched case. S56 of TOI-6255 is *discovery* in the joint fit and is never called independent validation for that joint model.

| Target | Discovery sectors | Holdout |
|---|---:|---:|
| GJ 367 | 9, 35 | 63 |
| TOI-6255 | 16, 56 | 83 |
| LHS 3844 | 101, 102 | 104 |
| TOI-6324 | 77, 78 | 85 |
| WASP-19 | 9, 36 | 62 |

Full [MAST CAOM](https://mast.stsci.edu/api/v0/_services.html) replies, including the pagination and exact product inventory, are preserved. Pin SHA-256, validate TIC, sector, time scale, cadence, FITS structure and every whole HDU checksum. All 15 official files have CHECKSUM but not DATASUM for nonempty HDUs. Astropy's header-only fallback on absent DATASUM flags those extensions; the [NASA FITS convention](https://fits.gsfc.nasa.gov/registry/checksum/checksum.pdf#page=2) instead requires summing the exact complete padded HDU in big-endian one’s-complement arithmetic (negative zero). All 45/45 HDUs pass this check. Unlike suppressing the warning this still rejects byte corruption; the synthetic arithmetic test explicitly flips one bit. Normalize positive finite PDCSAP after QUALITY=0 cuts. Time is BTJD (BJD TDB − 2457000). Do not fill missing times or re-center validation.

* Search uses independent [Astropy BoxLeastSquares](https://docs.astropy.org/en/stable/timeseries/bls.html) (Kovács et al. 2002), with frequency step bounded by accumulated transit-phase drift as motivated by [Ofir (2014)](https://ui.adsabs.harvard.edu/abs/2014A%26A...561A.138O/abstract). Broad single-sector search, then directly refit both discovery sectors jointly inside ±0.3% of the blind seed period, clipped to the original band. Record nearest competing-basin score gap, not its significance; cannot exclude harmonics outside this neighborhood. This is a local coherent search, not a universal algorithm or a port of Kepler TPS.
* Freeze both a raw normalized PDCSAP discovery arm and a 0.4-d running-median discovery arm, using the same fixed windows. Both arms use the same raw PDCSAP holdout. The extra detrending is a controlled sensitivity arm, not an optimized pipeline. Neither model is selected using holdout flux.
* At frozen expected transit centers, derive signed depth from a finite-exposure symmetric trapezoid, with local baseline and slope projected out by weighted QR. [Kipping (2010)](https://doi.org/10.1111/j.1365-2966.2010.17242.x) motivates exposure integration. Cadence interval approximates the rectangular exposure response. Both signs allowed. Require three in-transit samples and three side samples on each side farther than one duration; no overlap between fitted event windows. Fold the local depth estimates with inverse variance and residual-scale inflation. The resulting signed depth and formal score are diagnostics only: they do not capture correlated noise or probability, and cannot be read as calibrated sigma or substitute for production controls.
* Fixed within-sector phase controls at 1/8, 1/4, 1/2, 3/4; report nominal estimates separately in each temporal half and all controls. The controls share samples and the same known hosts, so they are not independent null targets; for a bright hot Jupiter off-phase behavior may contain astrophysical signal. No p-value, false-alarm rate, completeness or specificity estimate.

## Real outcomes

Rows below are signed depth (ppm), not measured astrophysical reference depth or a production validated result. A reported bracketed denominator is the number of usable event windows for the coherent prediction. All rows (including scores in both temporal halves and four phase controls) are in the TSV. Both preprocessing arms chose the same seed and coherent coordinates for all five targets; this controlled comparison does not implicate the added running-median detrending. It does not exonerate all detrending choices or the separate native Kotlin scheme.

| Target / holdout | Seed → coherent signed ppm | Coherent bracketed | Coherent nominal / strongest positive shifted formal score | Interpretation |
|---|---:|---:|---:|---|
| GJ 367 / 63 | −57 → +209 | 79 | 15.02 / 0.63 | A wrong frozen phase can invert the stack despite many covered events. Better coherent alignment restores the dip on previously unfit data. |
| TOI-6255 / 83 | +205 → +618 | 99 | 9.69 / 0.10 | Both nominal fits have 99 bracketed events; coverage shortage is not the reason for the weaker seed. The joint fit's S56 score is 10.45 even though prior standalone Kotlin BLS produced no seed. S56 now contributes discovery evidence; its result is not validation. |
| LHS 3844 / 104 | +2,670 → +3,279 | 47 | 19.88 / 0.63 | A strong stack alone is insufficient: fitted depths far exceed the ~696 ppm reference and the coherent period is ~3.67 s short of the published period. Production remains withheld; investigate template/systematics and sector-specific depth integrity. |
| TOI-6324 / 85 | +1,015 → +305 | 66 | 3.34 / 0.28 | Counterexample to always combining sectors: joint stack on S78 is comparably strong to seed, but independent S85 markedly worsens. Short-baseline fit does not ensure the right extrapolated phase. |
| WASP-19 / 62 | +5,413 → +21,004 | 27 | 101.41 / 3.45 | Bright positive control; recovery on the held-out product is clearer, not evidence for weak-target specificity. |

The covered/bracketed counts on S63 for GJ367 (81 vs 79) and S85 for TOI-6324 (66 vs 66) remain similar or identical as the signed signals change. These controls distinguish the observed failures from merely having no data in expected windows. They do not uniquely identify period error versus epoch error, physical variation, confidence calibration, residual correlated noise, or an alias of a different trial basin. Reference periods queried from [NASA Exoplanet Archive PSCompPars](https://exoplanetarchive.ipac.caltech.edu/docs/API_PSCompPars_columns.html) are preserved for post-hoc identity comparison only. In particular P=0.2381822504 d for TOI-6255 (reference 0.23818244), P=0.3219211388 for GJ 367 (reference 0.32192260), and P=0.2792085083 for TOI-6324 (reference 0.27922100). Relevant primary target sources: [Dai et al.](https://doi.org/10.3847/1538-3881/ad5a7d), [Goffo et al.](https://doi.org/10.3847/2041-8213/ace0c7), [Vanderspek et al.](https://doi.org/10.3847/2041-8213/aafb7a), [Lee et al.](https://arxiv.org/abs/2502.16087), and [Wong et al.](https://doi.org/10.3847/1538-3881/ab6d6e). For LHS depth context see the repository's `fixed-ephemeris-manifest.tsv`.

## Reproduce

From repository root, with Python 3.12:

```sh
python3 -m pip install -r repair_audit/planet_hunter/coherent-matched-requirements.txt
python3 repair_audit/planet_hunter/replay-coherent-matched.py /tmp/local-fits --self-test
python3 repair_audit/planet_hunter/replay-coherent-matched.py /tmp/local-fits > coherent-matched-results.tsv
```

The self-test covers signed inversion, a clean shifted synthetic control, frequency step, and checksum corruption. The full command retrieves/checks the 15 pinned files, performs 200 scored comparisons, and exit 0 does not imply scientific acceptance. Authentic MAST products can also be pre-fetched from the official direct archive and replayed from the digest-verified local cache. No Android emulator, CI, formal FAP or new production implementation was exercised.
