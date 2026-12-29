# SPOC cadence metadata and independent FITS identity checks

The [official STScI bulk-product page](https://archive.stsci.edu/tess/bulk_downloads/bulk_downloads_ffi-tp-lc-dv.html)
listed 110 distinct standard light-curve scripts (ordinary sectors 1–109 and
the separately numbered 1751 campaign) and 84 fast light-curve scripts
(ordinary sectors 27–109 and 1751) on 2026-12-21. The list is licensed-provider
metadata for those product families, not proof of all TESS observing modes,
a complete target/sector census, or accessible FITS for every listed product.

The existing pinned S1–100 120-second resource is preserved. The new
supplement contains **114,741 standard and 162,661 fast filenames** from all
94 applicable official scripts, with per-script source, bytes, SHA-256 and
sorted filename digest in [cadence-sources.json](cadence-sources.json).
The build tool parses each command as data, never executes scripts, and fails
if a listed source is missing or does not match the official product pattern.
The Android planner checks the exact bundled gzip SHA-256 before accepting it.

Adaptive Hunter now considers ordinary S101–109 standard products under the
existing frozen A/B planning rules. Normal manual profiles still use the
same verified live seed indices. The Adaptive receipt records both archived
index digests, the indexed but unselected 120-second sectors, 20-second
metadata-only sectors, and separately numbered campaign metadata. The
metadata cannot convert an unprocessed sector into a scientific negative.
Campaign 1751 is not treated as an ordinary chronological high sector.
The supplement changes Adaptive input identity. Prior receipts and results
are not reinterpreted as this new cohort; a run pinned to an earlier
identity must be restarted explicitly.

## Independent observation-level check

Exact [official FITS formats](https://archive.stsci.edu/files/live/sites/mast/files/home/missions-and-data/active-missions/tess/_documents/EXP-TESS-ARC-ICD-TM-0014-Rev-F.pdf#page=34)
were checked with the app's numerical FITS reader for real TIC 590241 in
S109. The standard file has 12,173 valid cadences at approximately 120 s.
The fast file has 78,567 at approximately 20 s. The routine verifies TIC,
sector, PDCSAP, quality handling, expected TIMEDEL and rejection of the
other cadence label. The pinned FITS hashes are in the replay script.

    python3 repair_audit/planet_hunter/replay-sector-cadences.py /tmp/sint-fits --kotlinc /path/to/kotlinc

These two files overlap in time. They are **not independent discovery and
validation sets**. Using fast data for the observations is not equivalent to
validating transit recovery on the fast stream: its cadence-aware detrending,
coverage/noise controls and higher row counts need their own validation before
production. The current two-product-per-group 120-second analysis, all
unselected group combinations, FFI cadences, and automatic discovery of
future releases remain scoped limitations. No new FAP or alerts were added.
