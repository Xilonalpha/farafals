# Public-frame duration-specific detectability context (not calibration)

The nine official two-minute SPOC CDPP tables were recovered byte-for-byte against the earlier receipts. The exact previously frozen public frame is unchanged: 6,406 stars, 14,869 A/B pairs and 20,154 distinct star-sector visits. The five existing 1-hour contextual strata are unchanged. No stars were added, removed, promoted, or chosen based on this result. The protected populations were not accessed.

Across 15 tabulated durations, we compare reported CDPP at duration d to ideal white-noise scaling of the same visit's 1-hour CDPP: r(d) = CDPP(d)*sqrt(d/1 hour)/CDPP(1 hour). This ratio is descriptive; the SPOC filtering and selection on low 1-hour CDPP mean it is not an estimate of the Hunter covariance or a proof of intrinsic temporal correlation. The whole-frame calculation was added as a supplementary selection-bias context, not a selection rule.

For the immutable 50 ppm stratum (25 hosts, 52 pairs), with the original illustrative 14 fully observed transit centers per sector and 7.1 contextual statistic:

| duration (h) | pairs meeting same contextual inequality | hosts | median r(d) |
|---:|---:|---:|---:|
| 0.5 | 36 | 16 | 0.765 |
| 1 | 52 | 25 | 1.000 |
| 1.5 | 41 | 20 | 1.266 |
| 2 | 32 | 17 | 1.542 |
| 3 | 30 | 15 | 2.093 |
| 6 | 26 | 12 | 3.570 |
| 15 | 19 | 9 | 6.624 |

At 3 hours the whole-frame median ratio is 1.367, versus 2.093 in the selected weak stratum. At 6 hours those ratios are 1.816 and 3.570. Thus simply scaling the 1-hour CDPP by sqrt(duration) is particularly misleading for the bright weak-depth roster and cannot justify choosing longer transits or estimating their recovery. Longer durations may not be compatible with individual stellar geometry or an orbital period of two days. The counts are not detections, actual observed coverage, or probabilistic limits. The complete aggregate result contains all 15 durations for the five original strata, plus the supplementary whole-frame ratios. Separate actual FITS injection/terminal comparison at matched false-alarm rate remains necessary. The 25 identities remain unchanged.

No provider request, FITS download, astrophysical identity admission, threshold change, or production modification was made. Certified independent nulls remain zero; FAP/FPP/NFPP remain unavailable.
