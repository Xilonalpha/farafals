# Historical Kepler events versus sealed native TESS scoped Hunter replays

This is a new cross-mission comparison of the previously authorized 10,000-reference scope, not a new experiment on protected data. The reference checkpoint was recovered at exact SHA-256 5571f0b36ef32f6bd3fd0985ce60b455fd477e461dbed7a2f8732e609e188f9a. The container also contains private material outside the reference scope; **only the prior authenticated reference queue and the 836 allowed replay directories were opened**, verifying every member against the preexisting reference-only receipt audit and checking the A-seal hash. All 19,958 original product receipts match the admitted geometry SHA/filename/sector; 9,978 complete A/B scoped Kotlin rows, and one native pair lacking a scoped replay, are distinguished. The original run script pins the Kotlin replay JAR SHA-256 362b79ebd527ede39b889e7c8f170a0a2c49b72987c9aa7ef0ab5d9ce7503459 and Kotlin runtime SHA. These are historical scoped native-FITS replay outputs, not the latest end-to-end worker or a fresh FAP calibration. No raw photometry or protected members opened.

## Blind period recovery at the previously used descriptive 1% criterion

All 149 historical KOIs linked to 138 reference hosts have archived complete scoped results. None of the recorded A blind diagnostic/accepted fit periods or B blind diagnostic/accepted fit periods is within 1% of the respective Kepler catalog period. This is not a detection sensitivity estimate because whether the underlying astrophysical signal was present and detectable in TESS is unknown, and many long periods are out of search range. For all 149, only 57 catalog periods fall inside the A search grid bounds (50 candidates and seven false positives); the one confirmed event is above the grid. Some simple harmonic near-matches occur; they do not prove orbital identity.

The 55 priority events with at least three all-box predicted centers in both TESS time hulls are more useful:

| Disposition | Events | True catalog period inside A grid range | A significant | A qualifies | Direct period recovery A/B | B repeat |
|---|---:|---:|---:|---:|---:|---:|
| Candidate | 47 | 45 | 14 | 2 | 0 / 0 | 0 |
| False positive | 8 | 7 | 2 | 0 | 0 / 0 | 0 |

For 47 candidates, 45 first fail A_BELOW_THRESHOLD, one B_NOT_RECOVERED and one B_PARTIAL; both A-qualifying cases are at other, nonassociated periods. For eight false-positive events, all first fail A_BELOW_THRESHOLD. The 52 in-grid periods are not necessarily sampled at the exact required resolution. No direct period match means no event-specific phase match can be established. The confirmed host has one nominal center in B and none A, incompatible with a multi-event A/B sensitivity test. No controls are declared null or disqualified solely by a catalog association.

## Event-specific historical precision

Join exact prior official CDPP archive (SHA-256 76feabf46362b91bf8fa2cdec92b771459e80e8c067ae8037cecde91f1e355c1) and 20,000 TIC-sector rows. For each event use Kepler catalog depth, nearest two bracketing published CDPP durations without extrapolation, and nominal predicted center count in the TESS observing hull: conditional proxy depth/CDPP * sqrt(count). This assumes the Kepler depth were also the TESS depth (not demonstrated), independent event noise, all nominal centers observed (not demonstrated), and ignores actual correlated noise, TTV, and distinct historical TPS input bytes. **This is not a measured SNR or an upper bound on actual detectability.** The 7.1 value is official SPOC statistical context only, not a new Hunter filter.

- 45/47 priority candidates and 7/8 priority false positives have usable duration and depth context. All 52 evaluable have both conditional proxy ranges entirely below 7.1. Three are unavailable; not zero.
- Candidate median A proxy 0.1197–0.1348, B 0.1278–0.1456; maximum A 4.5872, B 5.6791. False positives median A 0.3335–0.3964, B 0.3933–0.4821; maximum 0.9344/0.9529.
- Median conditional depth required for both nominal proxy values to reach 7.1 for priority candidates is approximately 6,098–6,829 ppm under the two CDPP choices. This is context, not a physical cutoff or recommendation to discard shallower events.
- The one confirmed event's A proxy is 0 because no predicted center is in A; B proxy 7.0969–7.6967, but only one center. No multi-event conclusion.

Results are reproducible byte-identically. The negative blind period recovery is a measurable observation about archived Hunter, and the CDPP context supplies one plausible explanation; it cannot establish whether these events are scientifically detectable in TESS or whether the algorithm alone failed. Do not retry ever denser grids on this selected cohort to force recovery. Appropriate next evidence would be actual event-level cadence and flux records for a separately qualified prospective population, matched sensitivity and false alarm rates, and independent nulls. No protected data, no production changes, no FAP/FPP/NFPP.
