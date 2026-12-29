# Investigation: restartable Horizons daily geocentric calendar windows

The current Investigation request (numeric target, Earth center 500@399, OBSERVER,
daily date bounds) pins NASA/JPL UT calendar minute output. Adjacent date windows of
up to seven day intervals include one common epoch. The parser verifies every
daily epoch, the provider header/specified target and center, UT, table format,
step, declared inclusive boundaries, static source metadata, and the complete CSV
row at the overlapping epoch. The seam row is then emitted once. A changed
source signature or overlap invalidates the segment cache; nothing is sealed.
Downloaded segments are distinct app-private, scope-keyed files (bounded read,
digest, fsync, atomic rename, 24-hour freshness). On rerunning the exact query
after interruption, validated segments are read first; work rebuilds the final
atomic archive and does not repeat those network requests. There is no HTTP
Range assumption or automated WorkManager retry. A daily rolling query launched
after its UTC date changes is a different scope. Unsupported modes (including
vectors, elements, subdaily or non-geocentric requests) keep the original
streaming path; they are not claimed resumable. The exact source mode and row
payloads, not byte-identical assembled source wrappers, are preserved. Scientific
ephemerides are calculated provider products, not observed measurements.

Source: [NASA/JPL Horizons API](https://ssd-api.jpl.nasa.gov/doc/horizons.html).
Real fixed fixtures in app/src/test/resources/investigation_horizons_resume,
stored gzip without altering their contents. Official queries use endpoint
https://ssd.jpl.nasa.gov/api/horizons.api, format=text, MAKE_EPHEM=YES,
EPHEM_TYPE=OBSERVER, CSV_FORMAT=YES, OBJ_DATA=NO, TIME_TYPE=UT, CAL_FORMAT=CAL,
TIME_DIGITS=MINUTES, COMMAND='499', CENTER='500@399', STEP_SIZE='1d'. Date bounds
are 2024-01-<DD> 00:00 with both ends included. Original SHA-256:

- 01–15: f57e334e248e0a4aff293abdeb151a46139c5234c974f7b828054acf45d71890
- 01–08: 74195176507fcae47a04f5704fa3e2f716c9fba7e921754851a19468f48a2015
- 08–15: d63ca8da2081406ff73498edd6a324c19fdba86525bcfb7d10499f878720d173

Run InvestigationHorizonsResumeTest. It interrupts before the second transfer,
then compares the resulting 15 scientific rows byte-for-byte against the full
official 01–15 CSV block and proves the first transfer was not repeated. The
parser rejects a missing epoch, a changed timescale, and a mismatched seam.

## Daily Cartesian vectors

The daily VECTORS path pins TDB, preserves the upstream default Ecliptic of
J2000.0 frame and KM-S units, and rejects mismatched output instead of replacing
it with transformed values. The parser checks both exact midnight Julian day
and the accompanying TDB calendar epoch. The cache key and metadata are
distinct from the observer UT path; older observer checkpoints are unchanged.
Unlike OBSERVER, the geocenter is represented by the provider's BODY CENTER
site. Updated support is still restricted to date-only daily numeric targets
at 500@399. Subdaily/non-geocentric vectors and ELEMENTS continue to stream
without persistent resume.

Source replay: the same query above with EPHEM_TYPE=VECTORS, TIME_TYPE=TDB,
and no CAL_FORMAT/TIME_DIGITS override. The three vector-* fixtures contain
the untouched gzip-compressed JPL responses. The complete Mars/Earth one-shot
response contains 15 rows, exactly equaling the two windows joined at one
verified shared vector. This is ephemeris product replay, not an observation.
- 4b3658731c12188abcf8631b6ca561511c6fae2d6fd6b9dff61568f189c5e66d  01-15.txt
- f4b922a26c17bdc1e9f723f6d6a0b9f00c7409ef787d85f5f3c7c174091140f8  01-08.txt
- eb7fc37165a68eff6205ead778fec1aff0872e8b218110b40f68ab2a493686ba  08-15.txt

## Subdaily vectors on a date-aligned grid

Date-only geocentric VECTORS accept positive integral minute steps dividing
1,440. Adjacent midnight-to-midnight windows are assembled without changing
phase, coordinate frame, units, or TDB epoch. The exact calendar grid and
expected count are checked. The Julian-day column must agree to the provider's
9 printed decimals, including half the binary64 ulp and half the printed digit
(7.5e-10 d, about 65 μs); the exact calendar token separately rejects any
shifted minute. No UT/TDB conversion or interpolation is performed. Minute
steps not dividing a day and ELEMENTS retain the old streaming path.

The three official Mars/Earth VECTORS fixtures in the same directory use
2024-01-01 to 03 TDB, the same provider query as the daily vectors and
STEP_SIZE='30m'. After an interruption the second run reuses the first window
and its 97 emitted rows are identical to the official one-shot table.
Original provider response SHA-256:
- 85c63a5aedbc8c24ebbb1867adb16cc6f34fae375de46f86d8beb7160f2daf0d  01-03.txt
- 43de130d192ad2198855e7a370c983da6252c4798fcc67ac04df57736756552d  01-02.txt
- d4209c8c7d79c17c806853c9df4a54477c26bc80529a01248e7ec2d6d4119658  02-03.txt
