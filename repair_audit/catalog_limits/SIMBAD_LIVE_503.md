# SIMBAD TAP live checkpoint

The official [CDS service status](https://simbad.cds.unistra.fr/) names the
Harvard CfA and IDIA mirrors and gives 2026-10-14 as last ingested data in the
CfA snapshot. CDS does not identify a service outage as an empty result.

A direct, small named-object check using the official
[SIMBAD URL guide](https://simbad.u-strasbg.fr/Pages/guide/sim-url.htx)
was attempted on 2026-12-21 from the same runner. The probe sent a numeric
OID, main identifier and coordinates query joining basic and ident for M31.
The primary CDS TAP synchronous endpoint returned its "Page unavailable"
HTML with HTTP 404 for JSON and CSV GET and JSON POST; the legacy Strasbourg
host also returned HTTP 404 for JSON POST. IDIA GET returned HTTP 503; CfA
did not produce HTTP headers before the probe timeout. The evidence is
specific to the tested runner and time, not a global mirror status guarantee.
No provider returned a valid count/rows envelope. Nothing was classified as
an astronomical non-match, and no separate catalog was substituted.

Reproduce the TAP/ADQL query envelope on an official endpoint:
```sh
curl -G --max-time 25 -sS -D - 'https://simbad.cds.unistra.fr/simbad/sim-tap/sync' \
   --data 'REQUEST=doQuery&LANG=ADQL&FORMAT=json' \
   --data-urlencode "QUERY=SELECT TOP 2 b.oid,b.main_id,b.ra,b.dec,b.otype,b.sp_type FROM basic AS b JOIN ident AS i ON b.oid=i.oidref WHERE i.id='M31' ORDER BY b.oid"
```

This does not validate the live Investigation target detector or the exact
International cone on a current SIMBAD snapshot. Existing documented fallback,
checkpoint, strict envelope, and provider attempt behavior remain untouched.
