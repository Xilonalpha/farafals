# Catalog coverage audit

Source baseline: `b8d3af0d49932f6b7f400da93ff2d7001af2da4d`. Line numbers in
`limits.tsv` refer to that revision and can be retrieved by `git show`.
These are scoped catalog findings, not an assurance of completeness across every API.

## Corrected

* The investigation path previously discarded all Exo.MAST identifiers after five.
  Preserve every returned label and its distinct sector/search span, including repeated
  event numbers in different spans. An empty TCE list means zero results for this
  response; an absent/malformed list is not proof of no matches. Neither case
  authorizes discovery claims. [STScI Exo.MAST DV service](https://exo.mast.stsci.edu/docs/dvdata_ws.html).
* Exact NASA Planetary Systems Composite Parameters host/name lookup no longer
  adds a client-side TOP 10. The blank-input temperature-range preview is a
  separate scoped sample, not the full archive. Server-side TAP quotas and scientific
  row validation still apply. [NASA Exoplanet Archive TAP](https://exoplanetarchive.ipac.caltech.edu/docs/TAP/usingTAP.html).

## Real evidence

On 2026-12-21, the official public GET
`https://exo.mast.stsci.edu/api/v0.1/dvdata/tess/231717326/tces/`
returned eight search-span identifiers; the last three were discarded by the old
client. The test-only response copy SHA-256 is
`e38bd8312852a68a9acfe4c85424aef95dc060be03fd64908dc2d1edbacfecdb`.
These are eight DV span/event entries, not eight distinct planets. An empty array
and malformed responses used in tests are explicitly artificial controls.

## Scope and next work

[USGS FDSN docs](https://earthquake.usgs.gov/fdsnws/event/1/) document the service
limit and 1-based offset. The dedicated Terra telemetry already pages the declared
window, checks each page and verifies counts; do not confuse it with the older
investigation snapshot or a screen preview. [NASA EONET v3 docs](https://eonet.gsfc.nasa.gov/docs/v3)
document limits and time windows but no offset parameter.

Gaia vetting within 60 arcsec already uses count + stable 64-bit keyset paging. Its
TOP 500 is a page size, not the former 30-source ceiling. Separate investigation
and international-catalog routes still have bounded samples; see the registry.
Cross-provider pagination, a persistent catalog checkpoint and restart tests on
a complete Android device matrix are not established by this patch.

## Regresii de utilizare raportate pe telefon
- **ARCHIVE-SYNC-20261222**: 16 rânduri locale, SYNC dezactivat, zero importuri NASA. [Raport, manifest TAP și replay](archive_sync_20261222/README.md). Corecții software verificate pe 24.235 rânduri NASA originale / 15.252 înregistrări reconciliate, 59/59 teste; confirmarea pe telefon rămâne deschisă.
