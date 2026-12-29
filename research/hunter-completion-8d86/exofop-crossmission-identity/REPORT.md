# Public cross-mission identity and KOI audit: actual catalog evidence, not photometric validation

This work qualifies public metadata against the existing authorized 10,000 reference records locally. No private TIC/KIC/EPIC was submitted to any service, and no identities from the reference roster are exported. No protected population or new photometry was accessed.

## Identity sources

The official ExoFOP resolver documentation (https://exofop.ipac.caltech.edu/tess/find_ticid.php) provides the complete dated KIC/TIC and EPIC/TIC crossmatches. Both compressed public snapshots returned HTTP 200, gzip integrity passed, and the complete row counts exactly match the published schema: 199,989 and 362,863 (562,852 combined). SHA-256, HTTP receipts with sensitive headers omitted, and original source URLs are included. The two static public tables remain available at their source URLs and the original downloaded bytes were retained locally; no redundant copies of the large public maps are committed.

The KIC map has 67 TICs with multiple KIC IDs; the EPIC map has 396 TICs with multiple EPIC IDs and 6,357 rows without a TIC. Both retain approximate position-based matches, so do not equate any catalog association to definitive physical identity.

In the 10,000 authorized reference targets:

- 228 TICs have a KIC link via the public table, 227 corroborating previously retained KIC associations; one new candidate link uses a 5 arcsec position match. The existing 93 KIC associations not present in the public crossmatch remain unresolved, not invalidated. Zero conflicting observed links among the 228 joins.
- 82 additional EPIC candidate associations were identified, including 63 via 2MASS, 13 via aliases, three prior matches and three 5 arcsec position matches. All 82 have a campaign field; no K2 confirmed planet ID field populated. None of these 82 previously had an EPIC alias in the reference metadata.
- 310 distinct reference targets have a KIC or EPIC match in the downloaded public maps. No observed source-sharing links within the reference via these maps, but missing mappings, legacy releases, Gaia ambiguity, aperture contamination and statistical dependencies are unresolved. These are candidate metadata links, not qualification as independent nulls.

## Kepler catalog cross-check

We obtained the complete official NASA Exoplanet Archive cumulative table (https://exoplanetarchive.ipac.caltech.edu/docs/API_kepcandidate_columns.html) without sending any private identities. Separate COUNT and ordered rows returned exactly 9,564 distinct KOI identifiers and 8,214 KIC hosts, including the physical disposition and individual not-transit-like, secondary, centroid and ephemeris-contamination flags. The raw archived public snapshot and query SQL are preserved. One catalog row contains koi_fpflag_nt=465, outside the documented binary domain; it is retained as invalid/unknown and not coerced; no joined reference KOI has an invalid flag.

All 321 KIC candidate links (existing plus public) were joined. **138 distinct reference targets have 149 cataloged KOI events**. Every one of these 138 has agreement between the existing KIC metadata and the ExoFOP primary TIC crossmatch. Catalog event classifications:

| NASA cumulative disposition | Distinct KOI events | Distinct targets (nonexclusive) |
|---|---:|---:|
| Confirmed | 1 | 1 |
| Candidate | 125 | 119 |
| False positive | 23 | 21 |

Three targets have both a candidate and a false positive; counts must not be added as disjoint. The 23 false-positive events include eight not-transit-like flags, eleven significant-secondary and four centroid-offset flags; these flags are nonexclusive and not independent verdicts. The additional confirmation is a cross-mission host-level association, NOT proof an actual transit was observed in the Hunter TESS products. The known event must be matched at the orbital/observational level before use; no inference that the remaining targets are null.

## New public ExoFOP DR3 resolver

ExoFOP's published TIC–DR2–DR3 crossmatch (https://exofop.ipac.caltech.edu/tess/gaiadr3_tic_crossmatch.php; https://doi.org/10.3847/2515-5172/ae5b91) is precomputed and gives direct public lookups. Three already-authorized public regressions (not a private-cohort or protected-membership query) returned exact decimal string identities, one result per query. Two previously verified MAST DR2/DR3 candidate links match ExoFOP exactly; the third has no prior MAST comparison. The crossmatch uses <100 mas and |delta G|<=0.2; its complete 33 GB compressed archive is too large for this environment and a filtered candidate association is not a full neighborhood/covariance or contamination certificate. Never upload the protected roster to a public resolver. The audited lookup is useful on new prospectively chosen public identities only.

Two deterministic local analyses reproduced byte-identically. The NASA public data and three public example responses may be checked using the supplied SHA receipts. The existing private reference file is needed to reproduce the aggregate locally. The aggregate shows why historical no-TCE alone is insufficient to qualify control populations: one cross-mission confirmed planet host and many candidate/false-positive signals warrant event-specific review. No target deleted, no null certified, no FAP/FPP/NFPP activated, no change to production or protected populations.
