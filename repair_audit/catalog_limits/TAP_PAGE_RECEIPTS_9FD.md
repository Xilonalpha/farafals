# Original TAP page receipts in Investigation archives

Gaia and SIMBAD use bounded, provider-scoped keyset pages. An interruption can
replay stored pages. Their final file used to expose only assembly time and
a general note about 24-hour checkpoint freshness, losing each page's
retrieval timestamp during the replay. Every accepted page now carries a
receipt inside the existing source-note line syntax of the sealed JSONL:
original retrieval UTC; replay flag; SHA-256 of exact ADQL and accepted TAP
JSON data array (not the whole HTTP body); previous and final exact IDs
encoded as strings; row count. The seal digest covers these notes, and
source notes never increase the scientific row count. Count-before/after,
numeric key ordering, validation and analysis semantics are unchanged.
Stable counts still do not prove an immutable external snapshot.

Already-expired checkpoint files or interrupted temporary page fragments
are evicted on next own-scope open using lazy directory iteration. The
cleanup does not remove a sealed archive or arbitrary neighboring files;
fresh-page replay and whole-archive rollback remain unchanged.

## SIMBAD asynchronous availability

[IVOA TAP 1.1 §2.2](https://www.ivoa.net/documents/TAP/20190927/REC-TAP-1.1.html)
and [Astroquery's SIMBAD UWS guidance](https://docs.astropy.org/projects/astroquery/en/stable/simbad/simbad.html)
describe asynchronous submission and polling. A direct, small asynchronous
form POST of M31 (one-row cap, VOTable) to the three official
/simbad/sim-tap/async resources returned 404 from Strasbourg, 503 from IDIA,
and no origin response from CfA within 24 s (proxy connect only). No job
Location or result was returned, so no existing catalogue query was replaced
with an unverified UWS implementation. [CDS service status](https://simbad.cds.unistra.fr/)
lists the mirrors. The separate, cache-labelled Sesame named resolver is unchanged.

## Real Gaia evidence replay

An official ESA Gaia DR3 request at ICRS RA 12°, Dec +89.9°, radius 0.25°
returned matching raw count responses of 1,346 and pages of 500, 500, 346.
Raw page SHA-256 values:
- a0dd8d6334a1da7f5d3599226cae5764ba27d486a2cfd3ef6e43d56851cc987f
- 420071b4ef78ecf07386d54cd9d3e613ba8b15f75be3a71ec119f2603e2c5aee
- f80f50050556cac122d693ec681b1080a8ddec67638679aa437f4e3cd5ad6513

The official payloads were independently replayed through the actual Kotlin
keyset/writer functions. A deliberate failure before the second retrieval
was followed by a rerun with one checkpoint restored, no repeat of the
first fetch callback, and exact ordered equality for all 1,346 raw rows.
The replay retained the initial local acquisition timestamp and receipt
hash, distinct from the final archive assembly time. Final seal check
passed; payload SHA-256
54c1f2708cdd470244df585a09d3360008bed17737bbbfd0cda50a1b8c858dae.
Standalone targeted Kotlin regression suite: 23/23, not Android execution.
