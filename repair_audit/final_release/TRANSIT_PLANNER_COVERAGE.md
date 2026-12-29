# Ground transit planner coverage

The reference catalogue is NASA Exoplanet Archive PSCompPars, which has one row per planet ([official column definitions](https://exoplanetarchive.ipac.caltech.edu/docs/API_PS_columns.html)). Pages are at most 250 rows, ordered by archive planet name and advanced using a strict name cursor. The terminal page must be empty; a repeated key, invalid body, or failed HTTP page fails the request, rather than returning an apparently complete prefix. The live catalogue is not an immutable snapshot across requests.

The default instrument preference is unrestricted. A user can optionally specify visual magnitude ceiling, inclusive period bounds, minimum depth (percent), and minimum duration (minutes). Magnitude missing from the archive is displayed as N/A when no magnitude limit is set. The former 80-object and fixed 12.8 / 0.3–15 d / 0.3% / 24-minute cuts are not used by default. Display cards are rendered lazily in the enclosing results list.

We still require a transiting flag, valid ICRS coordinates, positive finite period and midpoint, explicit BJD-TDB, a common published midpoint/period reference, physically admissible duration and depth, and the existing twilight, altitude and local prediction rules. This is ground visibility planning on qualifying published solutions, not proof of a transit or a census of all planets. TTV, covariance and precision timing limitations remain. The planner uses no catalogue ephemerides to change blind Hunter detections.

Live query control: 250 + 2 + empty, 252 distinct qualifying archive names; orbital periods 0.1768913 to 1047.8356 days. This confirms server paging and breadth, not 252 observable transits from any one location.
