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
