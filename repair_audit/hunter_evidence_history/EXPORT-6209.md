# Hunter stored review and export audit, 6209d23

Grouped intake describes scopes rather than assigning a separate criterion to each missing individual entry; no per-ID verdicts are inferred. Storage is not modified or migrated by export.

| Source range | Reconciliation |
|---|---|
| SCI-239–244 (group-only) | The hot list is limited to 12, not the retained archive. Typed ephemerides compare across the union of windows; the geometric match is not FAP. Ambiguous legacy windows are not observations. Archives remain consulted for duplicate suppression, with changed dispositions and distinct product lineages eligible for review. Actual notification display/crash-atomic delivery not established. |
| SCI-245–252 (group-only) | Typed ephemerides, some physical bounds, exact archive/record keys, SHA declarations and A/B digest distinctness are checked; original FITS files are not reread in export. JSON/CSV use Writer; preferences map, parsed JSON and dedup set still depend on retained data. 120-second PDCSAP/QUALITY_ZERO route stays distinct from 20-second FITS capability. Uncertainties/FAP remain unavailable. Complete retained history does not recover discarded records or associate newer run data with old rows. |
| SCI-315, SCI-333 | Isolated dip scopes remain distinct and historical timing-only lacks linked product proof. Structured width, depth and counts checked; synthetic regression establishes transport shape, not sensitivity. |
| 321, 330 | Export explicitly distinguishes declared legacy SHA from linked structured products; matching A/B SHA rejects the row. Lifecycle test now mixes rejected equal-SHA and good legacy review plus fresh run data and asserts exclusion/reporting rather than observational independence. |
| 331–332 | Existing correction validates physical depth vs signed diagnostics and prevents two unknown structured lineages from being declared equal. Not modified. |
| 334 | Canonical hash writer avoids a complete canonical String; reading still constructs a JSON tree and sorts object-property keys. No memory bound demonstrated on large real archives. |
| 335 | Token + pair + campaign required; exception limited to actual absent campaign at explicit legacy WorkManager resume call. Foreground service calls with legacy false. Existing lifecycle tests cover mixed stale/current values; actual Android migration not reexecuted. |

AutonomousPlanetHunterCard invokes only writeJson/writeCsv for the Hunter history snapshots. General scientific PDF outputs are separate and do not certify Hunter archives. New diagnostic quantities count keys in the SharedPreferences map, not all omitted rows, rejected mirrors or invalid derived copies; candidate and mono classifications and source scopes are unchanged. JUnit fixtures are synthetic, not astronomy observations.

SCI-315 adds a complete synthetic structured mono receipt round-trip and wrong-product SHA rejection test through both serializers (not a measurement). In coordination with SCI-326, CSV surfaces the three producer fields for held-out grid drift, drift scope and covariance availability when present. JSON preserves them inside the candidate/traced signal records. Grid sensitivity is not ephemeris uncertainty; unestimated covariance stays unestimated.
