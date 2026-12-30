# Reference replay: exact directional censoring of the fixed-B statistic

Existing authorized reference-only archive: 10,000 roster units, 9,978 complete scoped A/B pairs and 22 not complete. Reused the verified original manifest, 836 replay directories, A seals and exact product/geometry joins. No new observation or search; no protected roster read. Each reported value is a recorded historical score/gate precursor, not a confirmed planet or terminal-null result.

## Where evidence is missing

Of 9,978 reference pairs, 7,208 fixed-B contrasts are unavailable: **7,198** have no fixed-B result (A did not reach the significant-transit fit), **10** were explicitly NO_COVERAGE. All other 2,770 have measured contrasts. There are 1,587 B-blind significant results with non-significant A. Independent blind B search does not turn these into fixed-A B confirmations, and a missing result cannot be imputed as zero. In particular, treating this population as a fully observed joint null vector would silently conflate a structural selection outcome and a missing measurement.

| Original blind qualification | Count | Original numeric gate passed |
|---|---:|---:|
| neither side | 9,926 | 0 |
| A only | 22 | 0 |
| B only | 14 | 0 |
| both | 16 | 0 |

For the 14 B-only qualifications, 8 have no A-side significant ephemeris and no fixed-B result; 6 had a significant A fit but failed A qualification. Of the latter six, only two blind period values agree within the existing descriptive 1% multiplicative window, and neither has overlapping nominal fitted transit windows at the nearest extrapolated A center. No reverse B-only nomination was executed. Reversing A/B, taking a union, or choosing the best sector after seeing B would change the search family and require separate whole-process calibration.

Of 1,397 pairs with a significant blind fit in both sectors, 173 have direct periods within this descriptive window, 36 and 12 are near factor two and factor three respectively, and 1,176 are other. Among those 173 direct periods, 91 nominal B center comparisons lie within the sum of the two event half-durations and 82 outside; the calculation uses only saved A and B blind clocks (no re-fit or propagation covariance), so is not a physical consistency verdict. Eleven of the 1,397 have the fixed-status REPEATED but only nine pass the actual stricter repeat flag. No original numeric gate pass. Of the 16 blind qualifications on both sides, 14 direct periods and five nominal center overlaps; fixed-B outcomes 8 CONTROL_ALERT, 7 PARTIAL, 1 NOT_RECOVERED. Nevertheless no original repeat or numeric pass.

The full transition counts and exact decimal rational period/nearest-cycle comparisons are in RESULT.json. Independent SQLite cross-tabulation and binary64 geometry check agree; two executions produced identical aggregates. This resolves the recorded missingness decomposition and demonstrates that period agreement or two blind qualifications are not substitutes for independent fixed-ephemeris validation. None of the observed units is certified as a statistically independent null or planet, so these counts cannot validate sensitivity/FAP/FPP/NFPP. No thresholds, algorithms, or protected populations changed. No observation IDs included.
