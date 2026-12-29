# Investigation SIMBAD disk and Sesame paths

Investigation sends the existing main-name contains predicate to official SIMBAD
TAP. The primary CDS, IDIA and Harvard CfA are attempted independently; an
endpoint change always starts the count/keyset of that provider, never joins
two provider snapshots. A smaller in-memory preview is **not** submitted to
analysis for oversized scopes. Rows are archived in strict numeric OID order
and verified against fresh counts before and after paging. Same-provider pages
are persisted atomically with a digest and reused for up to 24 h; count equality
does not by itself prove a live catalogue snapshot retained the same members.
Archive metadata preserves host and known mirror freshness. A mirror returning
zero is not treated as an authoritative empty result.

If authentic TAP coverage is unavailable, the official CDS Sesame mirrors
can supply known-object **named position evidence only**. Use the SIMBAD-only
mode. The resolved J2000 position, raw response, cache flag and mirror URL are
saved separately in the archive and not fed to the general analytics or used
as a total/negative SIMBAD result. No NED/VizieR astronomy is mislabeled SIMBAD.
Both HTTPS requests for M31 on vizier.idia.ac.za and vizier.cfa.harvard.edu
returned HTTP 200 in the test. The exact text from IDIA is checked in:
requested M31, canonical M 31, RA 10.6847083°, Dec +41.26875° (J2000),
provider-reported cache. This is resolver evidence, not a restored TAP service.

Sources:
- [CDS Sesame protocol](https://cdsarc.cds.unistra.fr/doc/sesame.htx)
- [CDS SIMBAD service status and mirror list](https://simbad.cds.unistra.fr/)
- [CDS Sesame mirror listing](https://vizier.cfa.harvard.edu/)

Reproduce the exact official named-position response:
```sh
curl -fsS 'https://vizier.idia.ac.za/viz-bin/nph-sesame/-o/S?M31'
```

JVM tests exercise real Sesame parser and scope/error negatives, plus a
synthetic 20,001-row paging/interruption stress test (not observations).
No Android runtime or universal upstream catalogue availability is asserted.
