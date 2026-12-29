# Synchronized cross-source contrast dependence, same vs different detector

Scientific test of the distinction between shared hardware and shared photometric errors. The [TESS data products documentation](https://heasarc.gsfc.nasa.gov/docs/tess/data-products.html) and [SPOC LC tutorial](https://heasarc.gsfc.nasa.gov/docs/tess/LightCurveFile-Object-Tutorial.html) distinguish SAP and PDC light curves and systematics telemetry. Two previously authorized known-event development hosts (TIC 231717326 and 259377017) happened to share camera 3 CCD 3 in S98 but not in S97. Frozen plan SHA 64e727a764ea06ddf4b00318cec62f5801897289f7493379aeb3c2a152db04e6, no newly retrieved data and no protected populations. Original four FITS SHA and independent CFITSIO checks verify 1,613,340 table fields and all 114,450 admitted native timestamps/flux/errors. Exact CADENCENO intersection independently reproduced by dictionary; spacecraft time uses TIME-TIMECORR, not falsely equating barycentric observation clocks. S97 matched 29,426 cadences (max spacecraft-time difference 0.44s), S98 matched 25,802 (0.0s). Strict contiguous joint cadence partition, nonoverlapping 3N blocks, central vs equal flanks. Exclude only blocks touching the two fixed previous A-only transit windows; no null label (other astrophysical variability, additional transits and temporal dependence may remain).

| Sector | Pair hardware | duration N | retained blocks | PDC contrast Pearson | SAP | background | POS_CORR1 | POS_CORR2 |
|---|---|---:|---:|---:|---:|---:|---:|---:|
|97|different|15|577|0.0119|0.0570|0.4689|-0.8045|-0.9407|
|97|different|30|269|-0.0409|0.0105|0.8101|-0.8206|-0.8641|
|97|different|60|120|-0.0831|-0.0104|0.9343|-0.5841|0.1290|
|97|different|120|49|-0.1011|0.0042|0.9353|-0.8715|0.8694|
|98|same|15|508|0.0262|0.0623|0.3857|0.9885|0.9736|
|98|same|30|232|-0.0142|0.0031|0.8542|0.9934|0.9608|
|98|same|60|103|-0.0683|-0.0573|0.8697|0.9653|0.9886|
|98|same|120|45|-0.1386|-0.0211|0.9165|0.8882|0.9988|

The 1,903 blocks across durations are **not independent statistical units**; even disjoint time blocks of one pair are not independent hosts. S98 pointing correlations are strong and synchronous, while the actual local PDCSAP and SAP contrast correlations remain small in magnitude (max |r|=0.1386 and 0.0623). This demonstrates that shared detector/time geometry alone neither measures dependence of the final score nor proves independence. Different detectors also share spacecraft motion/background. Correlation is descriptive and nonlinear/tail dependence remains completely unresolved. No p-value assigned.

A single simple peer regression fit entirely on S97 for each predeclared duration, target direction and representation (SAP/PDC) was applied to S98 without B refitting, 16 comparisons. The largest RMS reduction is 0.246% (PDC, N=60, target 231717326); the worst deterioration 0.496% (PDC, N=120, same target). Mixed signs, no substantial transfer benefit, no parameter chosen or new production model. This comparison does not imply the original Hunter terminal outcome is independent or evaluate a joint-null law; it is a useful falsification of simply subtracting a peer using a coefficient from a different detector regime. No change to prior fixed A/B planet validation.

Rerun freeze.py and run.py against archived public custody (reused CFITSIO verifier). RESULT.json deterministic SHA 271c4da833b5add35d65dfac87012d893a8fb9dacd45ac9cdf59231a5820c62a; independent direct contrast arithmetic and covariance checks passed. Full lossless compact SHA 52f46240a68e9c4ce21f8bcbe0fb6ea788dcb9286e38ce3e2e122d4af5b86fd2 retained locally; SUMMARY.json is sufficient to locate and reproduce all results without a redundant archive. FAP/FPP/NFPP, independent null count and production thresholds unchanged.
