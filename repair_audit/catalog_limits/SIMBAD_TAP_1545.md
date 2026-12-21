# SIMBAD TAP synchronous check, 21 December 2026, approximately 15:45 CET

The [CDS SIMBAD service notice](https://simbad.cds.unistra.fr/) identifies the
[Harvard mirror](https://simbad.cfa.harvard.edu/simbad/) and the
[IDIA TAP endpoint](https://simbad.idia.ac.za/simbad/sim-tap/). One read-only
GET was made per host from the same environment, with a 23-second deadline,
following HTTPS redirects only. The ADQL was
`SELECT TOP 2 main_id,ra,dec FROM basic WHERE main_id='HD 189733'`.

| Host | Observed outcome |
|---|---|
| simbad.cds.unistra.fr | HTTP 404, HTML titled “Page unavailable — CDS” |
| simbad.u-strasbg.fr | HTTP 404, same page title |
| simbad.idia.ac.za | HTTP 503, upstream connection timed out before response headers |
| simbad.cfa.harvard.edu | No HTTP response within the 23-second deadline |
| simbad.harvard.edu | No HTTP response within the 23-second deadline |

No provider returned an ADQL result, so this does not establish that the object
is missing or that the app's TAP schema/provenance checks have passed. It also
does not establish that every region sees the same outage. No mirror was added,
no spatial result was substituted from Sesame, and TLS requirements were kept.
