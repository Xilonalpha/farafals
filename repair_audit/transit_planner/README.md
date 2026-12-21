# Transit planner audit: observer site, civil display clock, and UTC endpoints

Baseline: `a7962e8fc98874972353bf7d9cea6af5c8f9b54f`. This is the XILON
Discovery transit planner, separate from the curated Sky Radar and GPS alert
path audited previously.

- **Clock/site:** the old label used the phone's default zone even for a
  distant observing site, and egress had no date. Site and display zone are
  now captured in the same result snapshot. Romanian presets use
  `Europe/Bucharest`. GPS coordinates alone do not identify a civil time
  zone: their display uses UTC. Manual latitude/longitude can be entered
  by signed degrees and paired with an explicit IANA zone (e.g.
  `Europe/Rome`, with blank defaulting to UTC). Both endpoints show date,
  offset and time; the zone name accompanies them. This preserves the
  distinction when local clocks repeat during a DST change.
- **Timing:** invert each BJD-TDB endpoint and the midpoint separately,
  not midpoint-only inversion followed by a UTC arithmetic duration.
  Reject windows that are not ordered after inversion/quantization.
  This remains an approximate heliocentric/geocentric timing model; the
  civil display zone does not change the astronomical computation or imply
  a precise topocentric light-time correction.
- **Visibility:** the header now shows the actual midpoint elevation threshold
  and selected twilight limit. The card indicates whether its three evaluated
  instants meet the limits; it does not claim continuously validated sky
  conditions. The entry guard for partial visibility remains unchanged.
- **Catalogue:** keep the existing conservative explicit BJD-TDB and
  identical period/epoch reference admission. Label the number of rows
  returned by the **server-prefiltered query** and exclusions made after
  arrival; neither is an estimate of all transiting records.

## Source and controls

NASA Exoplanet Archive TAP on 2026-12-21 returned **4,833** `tran_flag=1`
PSCompPars rows and **629** rows meeting this planner's server filters in
two separate diagnostic COUNT queries (exact responses supplied). This
is a live comparison, not an atomic catalogue census. The app does not
subtract results of separate live queries or claim to know which objects
were excluded by a mutable server snapshot.

Queries, endpoint `https://exoplanetarchive.ipac.caltech.edu/TAP/sync`,
parameters `query=<URL-encoded ADQL>&format=json`:

```sql
select count(*) as rows_count from pscomppars where tran_flag=1
select count(*) as rows_count from pscomppars
where tran_flag=1 and pl_name is not null and ra >= 0 and ra < 360
and dec >= -90 and dec <= 90 and pl_orbper > 0 and pl_tranmid > 0
and pl_tranmid_systemref = 'BJD-TDB' and pl_tranmid_reflink = pl_orbper_reflink
and pl_trandur > 0 and pl_trandep > 0 and pl_trandep < 100
```

[Archive table documentation](https://exoplanetarchive.ipac.caltech.edu/docs/API_PSCompPars_columns.html),
[Eastman et al. on timing reference frames](https://doi.org/10.1086/655938),
[USNO twilight definitions](https://aa.usno.navy.mil/faq/RST_defs).

Regression controls: `TransitObserverClockTest` covers Rome/Bucharest with
a different phone zone, egress across midnight, ambiguous DST fold, invalid
manual site inputs, and endpoint inversion on a controlled window using
archived TOI-1231 b coordinates and duration. `TransitPlannerSnapshotTest`
uses a local synthetic transport fixture to check query/eligibility counts and
observer state. Neither constitutes an observational transit detection.

Not covered by these tests: interactive Android validation, a separately
measured observatory's topocentric ephemeris, continuous visibility between
sampled instants, weather/horizon or orbital prediction uncertainty.
