# Gaia DR4 — lot 114 revision
Archives 104–114 scanned for Gaia DR4 text in Kotlin, Java, XML, JSON, Markdown and TXT. Only reports in 113–114 matched. Earlier archives not available for byte inspection.
Added independent DR4 TAP health probe and DR4-first investigation catalogue selection when probe reports online. DR3 remains available and retains historic IDs. DR4 IDs are namespaced; reference epoch read from catalogue. Existing exoplanet vetting and stellar-property crossmatch remain DR3 intentionally; no claim of DR4 vetting or orbital pipeline integration.
ESA schema: https://gea.esac.esa.int/archive/documentation/GDR4/Gaia_archive/chap_datamodel/sec_dm_main_source_catalogue/ssec_dm_gaia_source.html
Live curl probe failed DNS resolution; no Android compilation or live response validation. Static checks only. No fallback after an individual DR4 query failure; DR3 selected when DR4 health is not online.


## 2026-12-23 — transport and release verification

Historical live failure: workflow run 50292121866, job 155124624760, both ESA requests HTTP 429; the one-shot audit had no retry, and only required one release to succeed.

- Android: the injected ESA Retrofit GaiaApi now uses a shared cancellable retry policy for HTTP 429/503. Delta-seconds and HTTP-date Retry-After are lower bounds; missing headers use exponential backoff; a cooldown beyond the wait budget propagates the actual failure instead of retrying early or returning empty results. At most four retries per operation; cooldown is process-local. The read deadline is 60 s and call deadline 75 s, because ordered live cone pages took 32.23/34.12 s. Diagnostics preserve HTTP status without response body. The existing 500-row keyset pagination, independent ordered-ID check, terminal page, and fail-closed contamination remain unchanged: no 30-neighbor cap.
- CI: exact release-specific CSV columns, integer source_id without floating-point conversion, adaptive page size at most 500, explicit empty page, strict IDs, spherical cone check, before/after counts and digest. Both releases must pass, not just one. Deterministic simulated transport/parser regressions are labelled as tests, separate from observations. The exact Python self-test passed locally; new Kotlin regressions await actual CI. No science acceptance is inferred.
- ESA DR3 COUNT=23 and DR4 COUNT=25 were independently returned live in the 60-arcsec fixture at RA=97.0957165°, DEC=-65.5786149°. DR3 returned two ordered pages and an empty continuation, but a subsequent recount returned HTTP503, so that attempt is explicitly not certified complete. Optimizing query execution and retries cannot guarantee server availability.
- DR4 gaia_source is the consolidated high-quality main table, not all DR4 source populations. Its source IDs must be namespaced by release (numeric equality does not establish identity) and its reference epoch is J2017.5 TCB; DR4 RUWE may be null for certain solutions. A position-only match is not orbital identity and null/failed catalog access is not clearance of contamination.
- ESA TAP supports asynchronous UWS for large queries; the bounded synchronous keyset pages already comply with the documented 2000-row sync ceiling, permit resumption, and avoid downloading all result rows into RAM. The small test cone does not justify introducing a second unvalidated Android transport. AIP and ARI are documented partners but returned HTTP503/timeout during this check; do not activate unverified automatic Android mirror fallback, mix release populations or claim commercial redistribution permission. No TLS exceptions.

References:
- https://gea.esac.esa.int/archive/documentation/GDR4/Gaia_archive/chap_datamodel/sec_dm_main_source_catalogue/ssec_dm_gaia_source.html
- https://gea.esac.esa.int/archive/documentation/GDR4/Gaia_archive/chap_archive/sec_cu9arch_intro/ssec_cu9arch_TAP.html
- https://docs.astropy.org/projects/astroquery/en/latest/utils/tap.html
- https://gaia.aip.de/cms/data/catalogues/
- https://gaia.ari.uni-heidelberg.de/help.html
