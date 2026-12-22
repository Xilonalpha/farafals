# Two paired TESS samples and a period ambiguity check

Parent ae1a73ae92a7218624aa2fda3e8c72139ec9e577. All fits here are controlled JVM replays of compiled app methods, not Android or end-to-end alerts. No injected flux. No local FAP or new inferred planets. Inputs comprise 38 STScI SPOC files, 19 distinct TICs, 572293 finite quality-zero time/flux pairs (including nonpositive flux). Astropy verified SHA-256, header TIC and sector, NASA pscomppars names, periods, percent-to-ppm conversion and EB catalog periods. No invalid uncertainties in these pairs. The new review-only path for incomplete weights has unit coverage only.

## Development sample

Selection before flux inspection used the previous cohort script, adding the previous 12 targets to exclusions and changing the deterministic rank seed. Kepler-78 had appeared in the metadata screen. This sample informed the new rule and cannot validate it independently. As in the previous replay, a period match is any peak within 1% in one of three bands. Each TIC counts once per trend. Short bands are diagnostic. Full numeric means the original A, B and repeat tests before catalog checks or alias review.

* Kepler-78 b matched 0.354854 d in SHORT but only one supported A event on original trend.
* TOI-1860 b missed 1.066211 d. Standard A picked 4.426988 d at SDE 3.30. B also has a control hit.
* TOI-163 b matched 4.230797 d with 5/5 B and zero controls on both trends.
* TOI-1347 b missed on original trend (11.06367 d). Alternate found 0.847487 d but only one supported A and 1/26 B.
* Period matches original 2/4 and alternate 3/4. Full numeric 1/4 either way. One of six EBs passed each trend. TIC 229751802 returned 0.774324 d, approximately 3/2 of 0.516255 d. The shorter fit shows strong secondary events. The standard fit has 31/31 B and zero quarter-phase controls. Both intervening thirds repeat in A and B. The new check sends this period to harmonic review, reducing unflagged numeric EB passes here to 0/6. No change in eligible official alerts is established because the catalog already excludes these EBs.

## Fixed rule and subsequent sample

Test two fixed offsets P/3 and 2P/3, using the A depth, duration and epoch. Require the existing repeat policy for both offsets in both groups. Only use disjoint groups with duration below P/6. No period adjustment on B. No classification of the star. The check is conservative and could also flag a genuine shorter-period signal or commensurate events. It does not resolve detached EBs at their true period. Prior regression accepts TOI-824 b and HAT-P-2 b numerically, and still misses the EB nature of 178284729.

The fourth selection excluded the third before fetching flux and used a separate SHA ranking. No weak or ultra-short eligible planet remained in the selected strata. Original trend full numeric before and after the check was 1/3 planets, 1/6 binaries. TOI-1295 b has 8/8 B and zero controls. OGLE-TR-182 b returned 1.81651 d versus 3.9791 d with SDE 2.95. Alternate search produced no rows for this TIC, so it is unavailable. TOI-1743 b returned 0.704772 d versus 4.266046 d, SDE 4.50 and 0/29 B. Detached EB 233120979 matched 5.96346 d with 4/4 B. It passed original numerical checks and was not a third alias. Preserve the EB catalog veto. No gain in independent sensitivity or false-positive rejection is demonstrated. Do not combine this selected panel with calibration data.

## Reproduction

Use an external copy of this folder. Create inputs and data directories. Run get.py and verify source-sha256.txt with sha256sum -c. Rerunning freeze-roster.py requires the repo root as argument and a shared inputs directory in holdout. For frozen replay keep selection.tsv and use fetch.py then manifest.py in each folder (copy both scripts into holdout). Preserve the pinned manifests to verify downloaded bytes. From the repository root pass the metadata directory and both FITS directories to verify-inputs.py. After compiling debug Kotlin run bash replay.sh with a scratch output path followed by both FITS directories. Run score.py with and without --holdout. Each alias.tsv line gives TIC, band, trend, period and conflict flag among numeric passes only. regression-alias.tsv uses prior cohorts in individual-noise-20261222 and cross-trend-review-20261222. NASA TAP and STScI indexes can change.
