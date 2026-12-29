# ESO ObsCore synchronous failure and verified async continuation

The [ESO TAP Query Management docs](https://archive.eso.org/programmatic/tapqm.html)
document Universal Worker Service job submission. The application uses the
exact same ordered ADQL query but submits it to the official async service.
Anonymous job creation returns 303, the documented POST PHASE=RUN operation
on the job resource starts it, and phase polling must return COMPLETED
before the official CSV result is admitted. Missing, redirected, timed-out,
partial or on-error responses are not empty validated pages. The returned job
URL is strictly checked against archive.eso.org and the expected path.
The keyset, validated continuation receipts and cache identity do not mix
mirrors, stale or concurrent transports.

## Real ESO evidence, 21 December 2026

The first-page footprint is the existing 60 arcsec cone around TOI-700,
(97.0967865903209, −65.5793115481931) degrees. This is a catalog positional
query, not verification that the pointings are observations of that specific
planet. ESO describes RA and Dec in FK5/J2000: the small reference-frame
distinction is retained as a caveat.

The production Kotlin client accepted **248 out of 248** ObsCore rows:
51, 51, 51, 51 and 44, then a verified header-only CSV continuation. The
first three page body SHA-256 values were
`1095eb06d60dc6571384880eda0c32242642f04f7dfa4ae89f653df3cfa0bdef`,
`2ee02e813000cba3b34c977641b7cc69ce44d23118253e3b10f26b123a5a6541`,
and `685502f6e3ba2522774087b76991de30ab4e812be1df246ff90ce4f1c91f8816`.
The digest of the final empty CSV was
`14dc0479ffb5934e7a2b92f2b5943b2e46ec7b19871d87357c2cd9b90fc22b90`.
Use the current count on future runs because archive content can change.
ESO job results are short-lived; permanent reproduction should resubmit the
recorded ADQL scope through the official service.

Reproduce via the existing `InternationalLiveTest` CI. Its assertion still
requires ordered live continuation, not a local fallback. Thirteen isolated
Kotlin transport and parser tests passed. Android has not been run here.

SIMBAD was not replaced: Harvard exact TAP timed out and named/coordinate
routes returned HTTP 504; the Strasbourg and IDIA retries returned HTTP 404
and 503 respectively. The current [CDS service notice](https://simbad.cds.unistra.fr/)
identifies a service disruption and advertises the Harvard TAP mirror.
There is no validated SIMBAD population in this lot.
