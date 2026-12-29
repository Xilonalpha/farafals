# SIMBAD TAP alias coverage, 1711ea7 baseline

The [IDIA TAP GUI](https://simbad.idia.ac.za/simbad/sim-tap/) describes ADQL
and default VOTable output; its form links to the table list, capabilities,
synchronous and asynchronous resources. This is the SIMBAD service, not
Sesame. The [Astroquery SIMBAD source](https://docs.astropy.org/projects/astroquery/en/latest/_modules/astroquery/simbad/core.html)
constructs exact object queries with basic.oid = ident.oidref and ident.id equal
to the supplied name. Its list_columns example documents basic.main_id,
basic.otype_txt, basic.oid and basic.otype. This does not justify replacing
otype_txt with a different classification column. [IVOA ADQL §2.2.1](https://www.ivoa.net/Documents/REC/ADQL/ADQL-20081030.pdf)
permits table subqueries in predicates. The app preserves its existing
canonical-name pattern and adds the exact cross-identification as a membership
predicate, deduplicating by basic.oid even if an identifier appears twice.
The exact-identifier branch has the Astroquery predicate, but the union is
intentionally broader than query_object and is not equivalent to a name
resolver or positional catalog.

The production count-before, every keyset page, and count-after share the
same predicate. Archive metadata labels both semantics, and existing
checkpoints are scoped by the request text. No raw Sesame result is mixed
into TAP count or page provenance.

## Live probes

- Strasbourg: official GUI/TAP root, tables, capabilities, synchronous exact
  M31 VOTable, and TAP_SCHEMA.columns JSON all returned HTTP 404.
- IDIA: those five direct probes returned HTTP 503 with an upstream-connection
  error. The indexed GUI explains the intended protocol; it is not evidence
  that the backend returned live rows on this run.
- CfA: proxy CONNECT succeeded but no origin response or body arrived within
  24 seconds for those probes. [The official CDS notice](https://simbad.cds.unistra.fr/)
  describes the mirror's last-ingested 2026-10-14 snapshot; no fresh catalogue
  result is inferred.
- Existing cached Sesame receipt and separate fallback remain unchanged.

Sample reproducer using the same identifier predicate as Astroquery:
```sh
curl -GsS --max-time 24 -D - 'https://simbad.idia.ac.za/simbad/sim-tap/sync' \
   --data 'REQUEST=doQuery&LANG=ADQL&FORMAT=votable&MAXREC=3' \
   --data-urlencode "QUERY=SELECT DISTINCT TOP 3 basic.oid,basic.main_id,basic.ra,basic.dec,ident.id FROM basic JOIN ident ON basic.oid=ident.oidref WHERE ident.id='M31'"
```

Local tests isolate SQL construction, quoting, pagination and relational
duplicate controls; synthetic SQL tables are not SIMBAD observations.
No closure of live SIMBAD TAP or device UI execution is asserted.
