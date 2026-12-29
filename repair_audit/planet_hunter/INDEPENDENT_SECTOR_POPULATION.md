# Exploratory disjoint-sector population (not an alert validation)

Purpose: find out where blind search on genuine 120-second TESS data can and
cannot recover known objects. Do not equate any result on this targeted sample
with the false-positive rate, full population sensitivity, inventory of all
planets, or authority to promote production candidates.

1. Query [NASA PSCompPars](https://exoplanetarchive.ipac.caltech.edu/docs/API_PSCompPars_columns.html)
   for transiting confirmed rows; prospectively bound each exploratory tranche
   (25 rows for periods under 0.6 d, 25 for depths above 3%, 20 for depths
   between zero and 0.01%, 10 for circumbinary flags; sort by planet name).
   These are catalogue parameters, not measured TESS amplitudes.
2. Resolve canonical TIC ID through the [MAST CAOM API](https://mast.stsci.edu/api/v0/).
   Only page-complete results with exact native 120-second SPOC LC filenames
   qualify here. Ignore special campaign 1751 in ordinal comparisons; it is
   not a chronological continuation. Reject ambiguous duplicate products by
   sector. Rank by smallest sector-label gap and TIC; take at most three
   distinct hosts in each stratum, excluding the previous explicit Hunter
   pilot examples TOI-4860, TOI-6324 and LHS 3844. No flux or fit result was
   seen when selecting. Independent means disjoint A/B sectors on each host,
   not independent planet labels, transit templates, or calibration errors.
3. Manifest cells point to official MAST products, SHA-pinned before analysis.
   Check headers, uniform expected cadence, 120s native, PDCSAP, quality zero,
   and real BTJD chronology. Never substitute FFI/alternate cadence products.
   Require a chronological non-overlap; label an unavailable/malformed FITS or
   blocked analysis as blocked rather than a negative candidate.
4. Fit A alone. Evaluate B at its frozen epoch and period, with conventional
   phase controls and an additional +1/8-cycle off-event reference. The latter
   is correlated with the other evaluations on B and not proof of no planet.
   Compute existing odd/even and secondary morphology in each group.
   Catalogue period is checked post-hoc at a descriptive 1% agreement
   threshold only; this deliberately does not count harmonics as redetections.
   A circumbinary planet can be real with irregular transits: ordinary BLS
   controls may identify eclipses or other signals, not the catalogue planet.
5. Period ranges for this experiment: 0.20–0.60d in the USP stratum and 0.60d–30d
   otherwise, further bounded by half the shorter actual sector time span.
   Case-specific period bounds, deliberate pilot caps, and no alert
   inference are part of the output scope. No production gates change.
6. If a known period is independently repeated and both morphology checks pass,
   separately stress-test artificial gaps by retaining the first 60% of each
   one-day time block. The flux and errors of kept real samples stay unchanged.
   This tests one artificial data-loss mechanism, not the observational
   impact of all overlapping transit masks or all below-65% cases.

Reproduction with pinned Kotlin 2.2.21 and JDK 21:

    python3 repair_audit/planet_hunter/replay-population.py /tmp/hpop --kotlinc /path/to/kotlinc

Refresh metadata separately with `discover-population-metadata.py`; newer
archives/catalogues must not silently change the frozen manifest.

## Results (24 verified FITS, 12 selected TICs)

The frozen screening record contains 80 catalogue rows. Metadata yielded at
least two nominal native-120s products for 22/25 ultra-short rows, 19/25 deep
rows, 20/20 shallow rows and 10/10 circumbinary rows, before requiring unique
sectors, independent sorted BTJD spans, fresh host selection or FITS checks.
Only 3 distinct TICs per stratum entered this replay. The observed products,
screening metadata and outputs are pinned separately. Some hosts in the same
stratum share observing sectors and instrument systematics.

- **Deep:** TIC 46432937 b at a fitted 37,438 ppm passed fixed held-out 14/14
  (off-event 0/14) and both morphology checks. HAT-P-68 b's catalogue depth
  is above 3%, but fitted at 27,945 ppm and passed 9/9 (off-event 0/9).
  Kepler-785 b fitted at 34,807 ppm and matched the catalogue period, but
  recovered none of 12 fixed predictions in the independent sector.
  Even among very deep objects, a catalogue match or nominal high SDE
  cannot replace the independent repeat checks.
- **Ultra-short:** none of three previously unused transiting hosts gave a
  significant blind result in the tested 0.20–0.60d band. This challenges
  promotion of the expanded band; it is not evidence that these known
  planets do not transit.
- **Shallow:** no significant periodic result across three cases. Kepler-1121 b
  had one candidate event and its published period must be judged against the
  actual per-case band. A missed positive is not an observational null.
- **Circumbinary:** no significant result across three ordinary BLS control
  replays. Published planetary periods of 105.6–240.5d lie outside the bands
  supported by these adjacent individual sectors. This is coverage evidence,
  not a negative circumbinary detection or a test of a photodynamical model.
- **Artificial gaps below the 65% policy:** TIC 46432937 retained A
  1,761/2,997 and B 2,100/3,394, still fixed B 8/8; HAT-P-68 retained A
  1,812/2,931 and B 1,780/2,946, still B 5/5. These are structured deletion
  sensitivity checks on two deep positives with real surviving samples.
  They are not actual severely overlapping planetary masks and cannot
  validate a new residual retention policy.

All results are observational replay or explicitly labeled artificial deletion.
None changes production acceptance or enables classifications or probabilities.
